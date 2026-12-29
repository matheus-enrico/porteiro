package com.exemplo.app.controller;

import com.exemplo.app.model.EntradaInvalida;
import com.exemplo.app.model.Ferramenta;
import com.exemplo.app.model.Quem;
import com.exemplo.app.service.ChamadaService;
import com.exemplo.app.service.FrequenciaService;
import com.exemplo.app.service.RecusaService;
import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.json.jackson3.JacksonMcpJsonMapper;
import io.modelcontextprotocol.server.McpStatelessServerHandler;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpSchema.JSONRPCMessage;
import io.modelcontextprotocol.spec.McpSchema.JSONRPCNotification;
import io.modelcontextprotocol.spec.McpSchema.JSONRPCRequest;
import io.modelcontextprotocol.spec.McpSchema.JSONRPCResponse;
import io.modelcontextprotocol.spec.McpStatelessServerTransport;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * A porta das IAs. O protocolo (MCP sem sessão) é do SDK. Esta classe só faz a ponte com o HTTP, no lugar do transporte pronto
 * do Spring AI, porque ele não limita a frequência por pessoa e responde 500 a um corpo como "null".
 */
@RestController
public class McpController implements McpStatelessServerTransport {

    static final String QUEM = "quem";
    // Dinheiro não pode passar por número binário: 200.01 tem de chegar como 200.01.
    private static final McpJsonMapper JSON = new JacksonMcpJsonMapper(
            JsonMapper.builder().enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).build());

    /** O que o SDK espera em cada método. Fora disso, ele responderia com o erro interno dele. */
    private static final Map<String, Class<?>> FORMATOS = Map.of(McpSchema.METHOD_TOOLS_CALL, McpSchema.CallToolRequest.class,
            McpSchema.METHOD_INITIALIZE, McpSchema.InitializeRequest.class);

    private final FrequenciaService frequencia;
    private final RecusaService recusas;
    private final ChamadaService chamadas;
    private McpStatelessServerHandler protocolo;

    McpController(FrequenciaService frequencia, RecusaService recusas, ChamadaService chamadas) {
        this.frequencia = frequencia;
        this.recusas = recusas;
        this.chamadas = chamadas;
    }

    @Override
    public void setMcpHandler(McpStatelessServerHandler handler) {
        this.protocolo = handler;
    }

    @Override
    public Mono<Void> closeGracefully() {
        return Mono.empty();
    }

    public static Quem quem(McpTransportContext contexto) {
        return (Quem) contexto.get(QUEM);
    }

    @PostMapping("/mcp")
    ResponseEntity<?> recebe(@AuthenticationPrincipal Jwt cracha, @RequestBody(required = false) byte[] corpo, HttpServletRequest pedido) {
        Quem quem = Cracha.quem(cracha);
        JSONRPCMessage mensagem;
        try {
            mensagem = le(corpo);
        } catch (EntradaInvalida e) {
            // O que não dá para entender também gasta o limite: senão, bastaria mandar lixo para não ter limite nenhum.
            Optional<ResponseEntity<?>> demais = demais(quem, false, pedido);
            if (demais.isPresent()) {
                return demais.get();
            }
            throw e;
        }
        boolean ferramenta = mensagem instanceof JSONRPCRequest r && McpSchema.METHOD_TOOLS_CALL.equals(r.method());
        Optional<ResponseEntity<?>> demais = demais(quem, ferramenta, pedido);
        if (demais.isPresent()) {
            return demais.get();
        }
        McpTransportContext contexto = McpTransportContext.create(Map.of(QUEM, quem));
        if (mensagem instanceof JSONRPCNotification aviso) {
            protocolo.handleNotification(contexto, aviso).block();
            return ResponseEntity.accepted().build();
        }
        return mensagem instanceof JSONRPCRequest chamada ? json(responde(quem, contexto, chamada)) : ResponseEntity.accepted().build();
    }

    /** Conta a chamada. Se passou do limite, devolve a recusa, que já ficou no histórico. */
    private Optional<ResponseEntity<?>> demais(Quem quem, boolean ferramenta, HttpServletRequest pedido) {
        return frequencia.espera(quem, ferramenta).map(espera -> {
            recusas.conta("Chamadas demais em um minuto", pedido.getRemoteAddr(), quem);
            return devagar(espera);
        });
    }

    private JSONRPCResponse responde(Quem quem, McpTransportContext contexto, JSONRPCRequest chamada) {
        if (McpSchema.METHOD_TOOLS_CALL.equals(chamada.method())) {
            Object nome = chamada.params() instanceof Map<?, ?> p ? p.get("name") : null;
            if (!(nome instanceof String texto)) {
                throw new EntradaInvalida("falta o nome da ferramenta");
            }
            if (Ferramenta.de(texto).isEmpty()) {
                // O SDK recusaria sozinho, mas sem deixar rastro no histórico.
                return JSONRPCResponse.result(chamada.id(), Ferramentas.resultado(chamadas.chama(quem, texto, Map.of())));
            }
        }
        confereFormato(chamada);
        return protocolo.handleRequest(contexto, chamada).block();
    }

    private static void confereFormato(JSONRPCRequest chamada) {
        Class<?> formato = FORMATOS.get(chamada.method());
        if (formato == null) {
            return;
        }
        try {
            Objects.requireNonNull(JSON.convertValue(chamada.params(), formato));
        } catch (RuntimeException e) {
            throw new EntradaInvalida("os parâmetros de " + chamada.method() + " não estão no formato certo", e);
        }
    }

    private static JSONRPCMessage le(byte[] corpo) {
        try {
            JSONRPCMessage mensagem = McpSchema.deserializeJsonRpcMessage(JSON, new String(corpo == null ? new byte[0] : corpo, StandardCharsets.UTF_8));
            if (mensagem instanceof JSONRPCRequest r && (r.id() == null || r.method() == null)) {
                throw new IllegalArgumentException("sem id ou sem method");
            }
            return mensagem;
        } catch (IOException | RuntimeException e) {
            throw new EntradaInvalida("a mensagem não está no formato JSON-RPC 2.0", e);
        }
    }

    private static ResponseEntity<?> json(JSONRPCResponse resposta) {
        try {
            return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(JSON.writeValueAsBytes(resposta));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static ResponseEntity<?> devagar(Duration espera) {
        long segundos = Math.max(1, espera.plusMillis(999).toSeconds());
        ProblemDetail corpo = ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, "Espere " + segundos + " segundos e tente de novo.");
        corpo.setTitle("Chamadas demais");
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).header("Retry-After", String.valueOf(segundos)).body(corpo);
    }
}
