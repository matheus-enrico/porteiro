package com.exemplo.app.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.exemplo.app.IntermediarioDeMentira;
import com.exemplo.app.KeycloakDeMentira;
import com.exemplo.app.PorteiroTeste;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** O computador manda tudo passar por um intermediário (proxy). A conversa entre os programas do projeto não passa. */
class IntermediarioTests extends PorteiroTeste {

    // Antes de a central subir: quem guarda a configuração do computador a lê ao nascer.
    private static final IntermediarioDeMentira INTERMEDIARIO = new IntermediarioDeMentira();
    private static final KeycloakDeMentira KEYCLOAK = new KeycloakDeMentira();

    @DynamicPropertySource
    static void login(DynamicPropertyRegistry propriedades) {
        propriedades.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", KEYCLOAK::emissor);
    }

    @AfterAll
    static void sai() {
        INTERMEDIARIO.sai();
        KEYCLOAK.para();
    }

    @Test
    void keycloakEntradaESalasSaoChamadosDireto() throws Exception {
        long pedido = pedidoNovo("300.00");
        String pessoa = pessoaNova("bruno");
        String cracha = KEYCLOAK.assinado(d -> d.claim("preferred_username", pessoa).claim("equipes", List.of("gerencia")));
        String corpo = json.writeValueAsString(Map.of("jsonrpc", "2.0", "id", 1, "method", "tools/call",
                "params", Map.of("name", "reembolsar_pedido", "arguments", reembolso(pedido, "50.00", UUID.randomUUID().toString()))));

        MockHttpServletResponse resposta = mvc.perform(porMcp().header("Authorization", "Bearer " + cracha).contentType("application/json").content(corpo))
                .andReturn().getResponse();
        resposta.setCharacterEncoding("UTF-8");

        assertThat(INTERMEDIARIO.perguntas()).isEmpty();
        assertThat(resposta.getContentAsString()).contains("concluído");
        assertThat(reembolsosPagos(pessoa)).isEqualTo(1);
    }
}
