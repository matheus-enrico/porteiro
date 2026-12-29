package com.exemplo.app.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.exemplo.app.PorteiroTeste;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Crachás que o Keycloak nunca daria: vencidos, forjados, trocados. Quem assina aqui é uma imitação dele. */
class CrachaTests extends PorteiroTeste {

    private static final RSAKey CHAVE = chave();
    private static final RSAKey OUTRA = chave();
    private static final HttpServer IMITACAO = imitacao();
    private static final String EMISSOR = "http://localhost:" + IMITACAO.getAddress().getPort();
    private static final String CONSULTA = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":\"consultar_pedido\",\"arguments\":{\"pedido\":120}}}";

    @DynamicPropertySource
    static void emissor(DynamicPropertyRegistry propriedades) {
        propriedades.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", () -> EMISSOR);
    }

    @AfterAll
    static void para() {
        IMITACAO.stop(0);
    }

    private static RSAKey chave() {
        try {
            return new RSAKeyGenerator(2048).keyID("chave").generate();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static HttpServer imitacao() {
        try {
            HttpServer servidor = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            String eu = "http://localhost:" + servidor.getAddress().getPort();
            responde(servidor, "/.well-known/openid-configuration", "{\"issuer\":\"" + eu + "\",\"jwks_uri\":\"" + eu + "/chaves\"}");
            responde(servidor, "/chaves", new JWKSet(CHAVE.toPublicJWK()).toString());
            servidor.start();
            return servidor;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static void responde(HttpServer servidor, String caminho, String corpo) {
        servidor.createContext(caminho, troca -> {
            byte[] bytes = corpo.getBytes(StandardCharsets.UTF_8);
            troca.getResponseHeaders().add("Content-Type", "application/json");
            troca.sendResponseHeaders(200, bytes.length);
            troca.getResponseBody().write(bytes);
            troca.close();
        });
    }

    private static JWTClaimsSet.Builder certo() {
        return new JWTClaimsSet.Builder().issuer(EMISSOR).audience("central-mcp").subject("1").claim("azp", "claude-code")
                .claim("preferred_username", "ana").claim("name", "Ana Prado").claim("equipes", List.of("suporte"))
                .issueTime(Date.from(Instant.now().minusSeconds(600))).expirationTime(Date.from(Instant.now().plusSeconds(300)));
    }

    private static String assinado(RSAKey chave, Consumer<JWTClaimsSet.Builder> muda) throws Exception {
        JWTClaimsSet.Builder dados = certo();
        muda.accept(dados);
        SignedJWT cracha = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("chave").build(), dados.build());
        cracha.sign(new RSASSASigner(chave));
        return cracha.serialize();
    }

    private MockHttpServletResponse usa(String cracha, String origem) throws Exception {
        return mvc.perform(post("/mcp").header("Authorization", "Bearer " + cracha).content(CONSULTA).with(p -> {
            p.setRemoteAddr(origem);
            return p;
        })).andReturn().getResponse();
    }

    private List<String> motivosDe(String origem) {
        return banco().sql("select motivo from historico where evento = 'negado' and motivo like :o").param("o", "%vindo de " + origem).query(String.class).list();
    }

    private void recusa(String cracha, String motivo) throws Exception {
        String origem = pessoaNova("origem");
        MockHttpServletResponse resposta = usa(cracha, origem);
        assertThat(resposta.getStatus()).as(motivo).isEqualTo(401);
        assertThat(resposta.getHeader("WWW-Authenticate")).contains("resource_metadata=", "error=\"invalid_token\"");
        assertThat(motivosDe(origem)).containsExactly("Crachá recusado: " + motivo + ", vindo de " + origem);
    }

    @Test
    void oCertoEntra() throws Exception {
        assertThat(usa(assinado(CHAVE, d -> { }), "aqui").getStatus()).isEqualTo(200);
        assertThat(usa(assinado(CHAVE, d -> d.audience("http://localhost:8080/mcp")), "aqui").getStatus()).isEqualTo(200);
    }

    @Test
    void vencidoForjadoTrocadoOuIncompletoRecebe401EEntraNoHistorico() throws Exception {
        recusa(assinado(CHAVE, d -> d.expirationTime(Date.from(Instant.now().minusSeconds(1)))), "vencido");
        recusa(assinado(CHAVE, d -> d.issuer("http://outro.example")), "de outro emissor");
        recusa(assinado(CHAVE, d -> d.audience("outro-sistema")), "feito para outro sistema");
        recusa(assinado(CHAVE, d -> d.audience((String) null)), "feito para outro sistema");
        recusa(assinado(CHAVE, d -> d.expirationTime(null)), "sem prazo ou sem pessoa");
        recusa(assinado(CHAVE, d -> d.claim("preferred_username", null)), "sem prazo ou sem pessoa");
        recusa(assinado(OUTRA, d -> { }), "assinatura ou formato inválido");
        recusa(new PlainJWT(certo().build()).serialize(), "assinatura ou formato inválido");
        recusa("qualquer.coisa", "assinatura ou formato inválido");
    }

    @Test
    void crachaDoPainelComDestinoDeIaNaoServeEmLugarNenhum() throws Exception {
        assertThat(usa(assinado(CHAVE, d -> d.claim("azp", "painel")), "aqui").getStatus()).isEqualTo(403);
        assertThat(usa(assinado(CHAVE, d -> d.audience("central-painel")), "aqui").getStatus()).isEqualTo(403);
    }
}
