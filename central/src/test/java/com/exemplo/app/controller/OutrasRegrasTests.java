package com.exemplo.app.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.exemplo.app.PorteiroTeste;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** A mesma central, iniciada com outro politicas.yaml. */
class OutrasRegrasTests extends PorteiroTeste {

    @DynamicPropertySource
    static void regras(DynamicPropertyRegistry propriedades) throws IOException {
        Path arquivo = Files.createTempFile("politicas", ".yaml");
        Files.writeString(arquivo, Files.readString(Path.of("politicas.yaml")).replace("valor_direto: 200.00", "valor_direto: 100.00"));
        propriedades.add("porteiro.politicas", arquivo::toString);
    }

    @Test
    void comLimiteDe100UmReembolsoDe150EsperaAprovacao() throws Exception {
        String bruno = pessoaNova("bruno");
        assertThat(resultado(reembolsa(gerente(bruno), pedidoNovo("480.00"), "150.00"))).isEqualTo("aguardando");
        assertThat(resultado(reembolsa(gerente(bruno), pedidoNovo("480.00"), "100.00"))).isEqualTo("concluído");
    }
}
