package com.exemplo.app.client;

import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWKSet;
import org.junit.jupiter.api.Test;

/** A chave que a entrada de verdade mostra tem de ser a que a central sabe ler. A prova feita com ela se vê em SalasContratoTests. */
class ChavesDaEntradaContratoTests {

    @Test
    void aEntradaMostraUmaChaveDeAssinarESoAMetadePublica() throws Exception {
        JWKSet chaves = new ChavesDaEntrada(System.getenv("URL_ENTRADA")).busca();
        assertThat(chaves.getKeys()).singleElement().isInstanceOfSatisfying(ECKey.class, chave -> {
            assertThat(chave.getCurve()).isEqualTo(Curve.P_256);
            assertThat(chave.getKeyID()).isNotBlank();
            assertThat(chave.isPrivate()).isFalse();
        });
    }
}
