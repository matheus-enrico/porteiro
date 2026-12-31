package com.exemplo.app.client;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.time.Clock;
import java.time.Duration;
import java.util.Date;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Faz as provas da central. A chave nasce com o processo e nunca sai dele: não há senha para guardar. */
@Component
public class Assinatura {

    private static final String QUEM = "central";
    private static final Duration VALIDADE = Duration.ofSeconds(30);

    private final ECKey chave;
    private final Clock relogio;

    Assinatura(Clock relogio) throws JOSEException {
        this.relogio = relogio;
        this.chave = new ECKeyGenerator(Curve.P_256).keyUse(KeyUse.SIGNATURE).algorithm(JWSAlgorithm.ES256).keyID(UUID.randomUUID().toString()).generate();
    }

    /** Uma prova que só serve para este programa. */
    public String prova(String para) {
        JWTClaimsSet dados = new JWTClaimsSet.Builder().issuer(QUEM).audience(para).expirationTime(Date.from(relogio.instant().plus(VALIDADE))).build();
        SignedJWT prova = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.ES256).keyID(chave.getKeyID()).build(), dados);
        try {
            prova.sign(new ECDSASigner(chave));
        } catch (JOSEException e) {
            throw new IllegalStateException("não consegui assinar a prova", e);
        }
        return prova.serialize();
    }

    /** Só a metade pública, em JWKS. */
    public String chavesPublicas() {
        return new JWKSet(chave.toPublicJWK()).toString();
    }
}
