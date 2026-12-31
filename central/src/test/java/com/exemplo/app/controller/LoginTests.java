package com.exemplo.app.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.exemplo.app.LoginNoKeycloak;
import com.exemplo.app.PorteiroTeste;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Com o Keycloak de verdade e o realm do projeto. */
class LoginTests extends PorteiroTeste {

    private static final String CONSULTA = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":\"consultar_pedido\",\"arguments\":{\"pedido\":120}}}";

    @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}")
    private String emissor;

    private MockHttpServletResponse com(String cracha, MockHttpServletRequestBuilder pedido) throws Exception {
        return mvc.perform(pedido.header("Authorization", "Bearer " + cracha).contentType("application/json").content(CONSULTA)).andReturn().getResponse();
    }

    @Test
    void semCrachaRecebe401QueApontaParaOLogin() throws Exception {
        MockHttpServletResponse resposta = mvc.perform(porMcp().content(CONSULTA)).andReturn().getResponse();
        assertThat(resposta.getStatus()).isEqualTo(401);
        assertThat(resposta.getHeader("WWW-Authenticate")).isEqualTo("Bearer resource_metadata=\"" + ENTRADA.endereco() + "/.well-known/oauth-protected-resource\"");
    }

    @Test
    void oCrachaDaIaServeSoEmMcp() throws Exception {
        String ana = LoginNoKeycloak.cracha(emissor, "ana", "claude-code");
        assertThat(com(ana, porMcp()).getContentAsString()).contains("480.00");
        String elisa = LoginNoKeycloak.cracha(emissor, "elisa", "codex");
        for (String rota : new String[] {"/api/eu", "/api/historico", "/api/nao-existe"}) {
            assertThat(com(elisa, get(rota)).getStatus()).as(rota).isEqualTo(403);
        }
        assertThat(com(elisa, post("/api/solicitacoes/1/aprovar")).getStatus()).isEqualTo(403);
    }

    @Test
    void oCrachaDoPainelServeSoNoPainel() throws Exception {
        String carla = LoginNoKeycloak.cracha(emissor, "carla", "painel");
        assertThat(com(carla, porMcp()).getStatus()).isEqualTo(403);
        MockHttpServletResponse eu = com(carla, get("/api/eu"));
        eu.setCharacterEncoding("UTF-8");
        assertThat(eu.getContentAsString()).contains("Carla Pinto", "\"telas\":[\"gastos\",\"historico\"]");
    }

    @Test
    void oCrachaFeitoParaOutroSistemaRecebe401() throws Exception {
        // Mesma assinatura e mesmo emissor, outro destino.
        String cracha = LoginNoKeycloak.crachaDeOutroSistema(emissor, "ana");
        assertThat(cracha).isNotBlank();
        assertThat(com(cracha, porMcp()).getStatus()).isEqualTo(401);
    }
}
