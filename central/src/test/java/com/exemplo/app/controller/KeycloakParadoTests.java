package com.exemplo.app.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.exemplo.app.KeycloakDeMentira;
import com.exemplo.app.PorteiroTeste;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** A central ligada com o Keycloak já parado: ninguém entra, a resposta diz por quê, e tudo volta sozinho quando ele volta. */
class KeycloakParadoTests extends PorteiroTeste {

    private static final KeycloakDeMentira KEYCLOAK = new KeycloakDeMentira();

    @DynamicPropertySource
    static void emissor(DynamicPropertyRegistry propriedades) {
        KEYCLOAK.sai(true);
        propriedades.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", KEYCLOAK::emissor);
    }

    @AfterAll
    static void para() {
        KEYCLOAK.para();
    }

    @Test
    void semAsChavesNinguemEntraEDepoisVoltaSozinho() throws Exception {
        String cracha = KEYCLOAK.assinado(d -> d.audience("central-painel").claim("azp", "painel"));
        MockHttpServletResponse parado = eu(cracha);
        assertThat(parado.getStatus()).as(parado.getContentAsString()).isEqualTo(503);
        assertThat(parado.getContentAsString()).contains("Login fora do ar").doesNotContain("Exception");

        KEYCLOAK.sai(false);
        assertThat(eu(cracha).getStatus()).isEqualTo(200);
    }

    private MockHttpServletResponse eu(String cracha) throws Exception {
        MockHttpServletResponse resposta = mvc.perform(get("/api/eu").header("Authorization", "Bearer " + cracha)).andReturn().getResponse();
        resposta.setCharacterEncoding("UTF-8");
        return resposta;
    }
}
