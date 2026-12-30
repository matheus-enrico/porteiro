package com.exemplo.app.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.exemplo.app.EntradaDeMentira;
import com.exemplo.app.KeycloakDeMentira;
import com.nimbusds.jwt.JWTClaimsSet;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** No Docker Compose, as pessoas e a central acham a entrada e o Keycloak por endereços diferentes. O crachá traz os de fora. */
@SpringBootTest
@AutoConfigureMockMvc
class PorDentroTests {

    private static final String ENTRADA_DE_FORA = "http://entrada.exemplo:8090";
    private static final EntradaDeMentira ENTRADA = new EntradaDeMentira();
    private static final KeycloakDeMentira KEYCLOAK = new KeycloakDeMentira("http://login.exemplo/realms/loja");

    @Autowired
    private MockMvc mvc;

    @DynamicPropertySource
    static void enderecos(DynamicPropertyRegistry propriedades) {
        propriedades.add("porteiro.entrada", () -> ENTRADA_DE_FORA);
        propriedades.add("porteiro.entrada-por-dentro", ENTRADA::endereco);
        propriedades.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", KEYCLOAK::emissor);
        propriedades.add("porteiro.keycloak-por-dentro", KEYCLOAK::endereco);
    }

    @AfterAll
    static void para() {
        KEYCLOAK.para();
    }

    private MockHttpServletResponse usa(Consumer<JWTClaimsSet.Builder> muda) throws Exception {
        return mvc.perform(post("/mcp").header("X-Prova", ENTRADA.prova()).header("Authorization", "Bearer " + KEYCLOAK.assinado(muda))
                .content("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/list\"}")).andReturn().getResponse();
    }

    @Test
    void buscaAsChavesPorDentroEExigeOsEnderecosDeFora() throws Exception {
        assertThat(usa(d -> d.audience(ENTRADA_DE_FORA + "/mcp")).getStatus()).isEqualTo(200);
        assertThat(usa(d -> d.audience(ENTRADA.endereco() + "/mcp")).getStatus()).isEqualTo(401);
        MockHttpServletResponse outro = usa(d -> d.issuer(KEYCLOAK.endereco()));
        assertThat(outro.getStatus()).isEqualTo(401);
        assertThat(outro.getHeader("WWW-Authenticate")).contains(ENTRADA_DE_FORA).doesNotContain(ENTRADA.endereco());
    }
}
