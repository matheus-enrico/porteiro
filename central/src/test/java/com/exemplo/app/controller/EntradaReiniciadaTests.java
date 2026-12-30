package com.exemplo.app.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.exemplo.app.EntradaDeMentira;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** Com uma entrada só dela: trocar a chave da que os outros testes dividem pararia todos. */
@SpringBootTest
@AutoConfigureMockMvc
class EntradaReiniciadaTests {

    private static final EntradaDeMentira REINICIAVEL = new EntradaDeMentira();

    @Autowired
    private MockMvc mvc;

    @DynamicPropertySource
    static void outra(DynamicPropertyRegistry propriedades) {
        propriedades.add("porteiro.entrada", REINICIAVEL::endereco);
    }

    private int usa(String prova) throws Exception {
        return mvc.perform(get("/interno/regras").header("X-Prova", prova)).andReturn().getResponse().getStatus();
    }

    @Test
    void aEntradaReiniciaEAProvaNovaValeNaPrimeiraChamada() throws Exception {
        assertThat(usa(REINICIAVEL.prova())).isEqualTo(200);
        REINICIAVEL.reinicia("reiniciada-" + UUID.randomUUID());
        assertThat(usa(REINICIAVEL.prova())).isEqualTo(200);

        int antes = REINICIAVEL.buscas();
        for (int i = 0; i < 20; i++) {
            String inventada = EntradaDeMentira.prova(EntradaDeMentira.novaChave("inventada-" + i), "entrada", "central", 30);
            assertThat(usa(inventada)).isEqualTo(403);
        }
        assertThat(REINICIAVEL.buscas() - antes).isLessThanOrEqualTo(2);
        assertThat(usa(REINICIAVEL.prova())).isEqualTo(200);
    }
}
