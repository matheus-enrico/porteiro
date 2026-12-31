package com.exemplo.app.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.exemplo.app.LoginNoKeycloak;
import com.exemplo.app.model.Prazo;
import com.exemplo.app.model.SalaSemResposta;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Fala com as salas de verdade. Elas só obedecem à central que está no ar: a assinatura deste teste tem de ser recusada, e o que elas
 * respondem à ordem certa se vê como a IA vê: pela entrada, que passa à central.
 */
class SalasContratoTests {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final HttpClient REDE = HttpClient.newHttpClient();

    private final Assinatura desconhecida;

    SalasContratoTests() throws Exception {
        desconhecida = new Assinatura(Clock.systemUTC());
    }

    @Test
    void aSalaDePedidosRespondeACentralERecusaQuemElaNaoConhece() throws Exception {
        var sala = new SalaDePedidos(System.getenv("URL_SALA_PEDIDOS"), desconhecida, JSON);
        assertThatThrownBy(() -> sala.busca(120, Prazo.de(Duration.ofSeconds(2)))).isInstanceOf(SalaSemResposta.class).hasMessageContaining("respondeu 401");

        JsonNode resposta = chama("consultar_pedido", Map.of("pedido", 120));

        assertThat(resposta.path("resultado").asString()).isEqualTo("concluído");
        assertThat(resposta.path("pedido")).isEqualTo(JSON.readTree("{\"numero\":120,\"situacao\":\"entregue\",\"data\":\"2026-12-02\",\"valor\":\"480.00\"}"));
        assertThat(chama("consultar_pedido", Map.of("pedido", 99_999)).path("mensagem").asString()).isEqualTo("pedido não encontrado");
    }

    @Test
    void aSalaDeReembolsosPagaACentralERecusaQuemElaNaoConhece() throws Exception {
        var sala = new Sala("sala-reembolsos", System.getenv("URL_SALA_REEMBOLSOS"), desconhecida);
        Prazo prazo = Prazo.de(Duration.ofSeconds(4));
        assertThat(sala.ordena("/pagamentos", "{}", prazo).statusCode()).isEqualTo(401);
        assertThat(sala.ordena("/pagamentos/" + UUID.randomUUID() + "/encerrar", "", prazo).statusCode()).isEqualTo(401);

        Map<String, Object> campos = Map.of("pedido", 120, "valor", "1.00", "motivo", "Teste", "id", UUID.randomUUID().toString());

        assertThat(chama("reembolsar_pedido", campos).path("resultado").asString()).isEqualTo("concluído");
    }

    private static JsonNode chama(String ferramenta, Map<String, Object> campos) throws Exception {
        String cracha = LoginNoKeycloak.cracha(System.getenv("KEYCLOAK_ISSUER"), "bruno", "claude-code");
        String corpo = JSON.writeValueAsString(Map.of("jsonrpc", "2.0", "id", 1, "method", "tools/call", "params", Map.of("name", ferramenta, "arguments", campos)));
        HttpResponse<String> resposta = REDE.send(HttpRequest.newBuilder(URI.create(System.getenv("URL_ENTRADA") + "/mcp"))
                .header("Authorization", "Bearer " + cracha).header("Content-Type", "application/json").header("Accept", "application/json, text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofString(corpo)).build(), HttpResponse.BodyHandlers.ofString());
        assertThat(resposta.statusCode()).as(resposta.body()).isEqualTo(200);
        return JSON.readTree(JSON.readTree(resposta.body()).at("/result/content/0/text").asString());
    }
}
