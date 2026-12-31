package com.exemplo.app.controller;

import com.exemplo.app.model.MotivoDaRecusa;
import com.exemplo.app.model.Quem;
import com.exemplo.app.service.RecusaService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionException;
import tools.jackson.databind.json.JsonMapper;

/** Responde a quem veio sem a prova da entrada (403), sem crachá, com um que não vale (401) ou com um do lugar errado (403), e conta a recusa para o histórico. */
@Component
public class RecusaDeCracha implements AuthenticationEntryPoint, AccessDeniedHandler {

    /** Onde vem a prova. Na resposta, diz à entrada que o recusado foi ela, e não a pessoa. */
    public static final String PROVA = "X-Prova";
    private static final Logger LOG = LoggerFactory.getLogger(RecusaDeCracha.class);

    private final RecusaService recusas;
    private final JsonMapper json;
    private final String ondeEntrar;

    RecusaDeCracha(RecusaService recusas, JsonMapper json, @Value("${porteiro.entrada}") String entrada) {
        this.recusas = recusas;
        this.json = json;
        this.ondeEntrar = "Bearer resource_metadata=\"" + entrada + "/.well-known/oauth-protected-resource\"";
    }

    @Override
    public void commence(HttpServletRequest pedido, HttpServletResponse resposta, AuthenticationException erro) throws IOException {
        if (erro instanceof AuthenticationServiceException) {
            LOG.error("Não consegui conferir um crachá: o Keycloak não respondeu", erro);
            responde(resposta, HttpStatus.SERVICE_UNAVAILABLE, "Login fora do ar", "Não consegui conferir o crachá. Tente de novo.");
            return;
        }
        boolean veio = pedido.getHeader(HttpHeaders.AUTHORIZATION) != null;
        conta(veio ? "Crachá recusado: " + motivo(erro) : "Chamada sem crachá", pedido.getRemoteAddr(), null);
        resposta.setHeader(HttpHeaders.WWW_AUTHENTICATE, veio ? ondeEntrar + ", error=\"invalid_token\"" : ondeEntrar);
        responde(resposta, HttpStatus.UNAUTHORIZED, "Crachá recusado", veio ? "O crachá não vale. Entre de novo." : "Falta o crachá. Faça o login.");
    }

    @Override
    public void handle(HttpServletRequest pedido, HttpServletResponse resposta, AccessDeniedException erro) throws IOException {
        if (pedido.getUserPrincipal() instanceof JwtAuthenticationToken cracha) {
            Quem quem = Cracha.quem(cracha.getToken());
            conta("Crachá de " + quem.ia() + " usado no lugar errado", pedido.getRemoteAddr(), quem);
        }
        responde(resposta, HttpStatus.FORBIDDEN, "Sem permissão", "Este crachá não serve aqui.");
    }

    /** Quem chamou não é a entrada, ou não conseguiu provar que é. */
    public void semProva(HttpServletRequest pedido, HttpServletResponse resposta) throws IOException {
        conta("Chamada direta, sem passar pela entrada", pedido.getRemoteAddr(), null);
        resposta.setHeader(PROVA, "recusada");
        responde(resposta, HttpStatus.FORBIDDEN, "Sem permissão", "Aqui só a entrada chama.");
    }

    private static String motivo(AuthenticationException erro) {
        if (erro instanceof InvalidBearerTokenException && erro.getCause() instanceof JwtValidationException conferido) {
            return conferido.getErrors().iterator().next().getDescription();
        }
        return "assinatura ou formato inválido";
    }

    /** Com o banco parado a recusa continua valendo: quem não pode entrar não entra, mesmo sem a linha no histórico. */
    private void conta(String motivo, String endereco, Quem quem) {
        try {
            recusas.conta(motivo, endereco, quem);
        } catch (DataAccessException | TransactionException e) {
            LOG.error("Uma recusa de crachá ficou fora do histórico", e);
        }
    }

    private void responde(HttpServletResponse resposta, HttpStatus codigo, String titulo, String detalhe) throws IOException {
        ProblemDetail corpo = ProblemDetail.forStatusAndDetail(codigo, detalhe);
        corpo.setTitle(titulo);
        if (codigo == HttpStatus.FORBIDDEN) {
            corpo.setProperty(ErrosController.MOTIVO, MotivoDaRecusa.SEM_PERMISSAO.nome());
        }
        resposta.setStatus(codigo.value());
        resposta.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        resposta.setCharacterEncoding("UTF-8");
        resposta.getWriter().write(json.writeValueAsString(corpo));
    }
}
