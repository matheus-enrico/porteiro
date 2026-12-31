package com.exemplo.app.client;

import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import org.junit.jupiter.api.Test;

/** Fala com a central de verdade. A prova assinada com esta chave quem testa é a própria central, nos testes de contrato dela. */
class ChavesDaCentralContratoTests {

    @Test
    void aChaveDaCentralEAQueEstaSalaSabeLer() throws Exception {
        var chaves = new ChavesDaCentral(System.getenv("URL_CENTRAL")).busca().getKeys();

        assertThat(chaves).singleElement().isInstanceOfSatisfying(ECKey.class, chave -> {
            assertThat(chave.getCurve()).isEqualTo(Curve.P_256);
            assertThat(chave.getKeyID()).isNotBlank();
            assertThat(chave.isPrivate()).isFalse();
        });
    }
}
