package com.exemplo.app.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.exemplo.app.IntermediarioDeMentira;
import com.exemplo.app.SalaTeste;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.TestPropertySource;

/** O computador manda tudo passar por um intermediário (proxy). A busca da chave da central não passa. */
@TestPropertySource(properties = "teste=intermediario") // uma sala só para esta classe, que ainda não buscou a chave
class IntermediarioTests extends SalaTeste {

    private static final IntermediarioDeMentira INTERMEDIARIO = new IntermediarioDeMentira();

    @AfterAll
    static void sai() {
        INTERMEDIARIO.sai();
    }

    @Test
    void aChaveDaCentralEBuscadaDireto() throws Exception {
        MockHttpServletResponse resposta = envia("/pagamentos", CENTRAL.prova(), corpo(UUID.randomUUID(), pedidoNovo(), "50.00", "100.00"));

        assertThat(INTERMEDIARIO.perguntas()).isEmpty();
        assertThat(resposta.getStatus()).isEqualTo(200);
    }
}
