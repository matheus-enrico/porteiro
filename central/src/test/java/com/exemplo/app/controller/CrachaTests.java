package com.exemplo.app.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.exemplo.app.KeycloakDeMentira;
import com.exemplo.app.PorteiroTeste;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.PlainJWT;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Crachás que o Keycloak nunca daria: vencidos, forjados, trocados. Quem assina aqui é uma imitação dele. */
class CrachaTests extends PorteiroTeste {

    private static final KeycloakDeMentira KEYCLOAK = new KeycloakDeMentira();
    private static final RSAKey OUTRA = KeycloakDeMentira.novaChave();
    private static final String CONSULTA = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":\"consultar_pedido\",\"arguments\":{\"pedido\":120}}}";

    @DynamicPropertySource
    static void emissor(DynamicPropertyRegistry propriedades) {
        propriedades.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", KEYCLOAK::emissor);
    }

    @AfterAll
    static void para() {
        KEYCLOAK.para();
    }

    private MockHttpServletResponse usa(String cracha, String origem) throws Exception {
        return mvc.perform(porMcp().header("Authorization", "Bearer " + cracha).content(CONSULTA).with(p -> {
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
        assertThat(usa(KEYCLOAK.assinado(d -> { }), "aqui").getStatus()).isEqualTo(200);
        assertThat(usa(KEYCLOAK.assinado(d -> d.audience(ENTRADA.endereco() + "/mcp")), "aqui").getStatus()).isEqualTo(200);
        // O endereço antigo, de quando a IA chamava a central, deixou de valer.
        assertThat(usa(KEYCLOAK.assinado(d -> d.audience("http://localhost:8080/mcp")), "aqui").getStatus()).isEqualTo(401);
    }

    @Test
    void vencidoForjadoTrocadoOuIncompletoRecebe401EEntraNoHistorico() throws Exception {
        recusa(KEYCLOAK.assinado(d -> d.expirationTime(Date.from(Instant.now().minusSeconds(1)))), "vencido");
        recusa(KEYCLOAK.assinado(d -> d.issuer("http://outro.example")), "de outro emissor");
        recusa(KEYCLOAK.assinado(d -> d.audience("outro-sistema")), "feito para outro sistema");
        recusa(KEYCLOAK.assinado(d -> d.audience((String) null)), "feito para outro sistema");
        recusa(KEYCLOAK.assinado(d -> d.expirationTime(null)), "sem prazo ou sem pessoa");
        recusa(KEYCLOAK.assinado(d -> d.claim("preferred_username", null)), "sem prazo ou sem pessoa");
        recusa(KEYCLOAK.assinado(OUTRA, d -> { }), "assinatura ou formato inválido");
        recusa(new PlainJWT(KEYCLOAK.certo().build()).serialize(), "assinatura ou formato inválido");
        recusa("qualquer.coisa", "assinatura ou formato inválido");
    }

    @Test
    void crachaDoPainelComDestinoDeIaNaoServeEmLugarNenhum() throws Exception {
        assertThat(usa(KEYCLOAK.assinado(d -> d.claim("azp", "painel")), "aqui").getStatus()).isEqualTo(403);
        assertThat(usa(KEYCLOAK.assinado(d -> d.audience("central-painel")), "aqui").getStatus()).isEqualTo(403);
    }
}
