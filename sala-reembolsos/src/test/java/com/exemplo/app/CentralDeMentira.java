package com.exemplo.app;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/** Mostra a chave pública em /interno/chaves e assina provas, como a central, e também as que ela nunca assinaria. */
public final class CentralDeMentira {

    private final HttpServer servidor;
    private final AtomicInteger buscas = new AtomicInteger();
    private volatile ECKey chave = novaChave("k1");

    public CentralDeMentira() {
        try {
            servidor = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        servidor.createContext("/interno/chaves", troca -> {
            buscas.incrementAndGet();
            byte[] corpo = new JWKSet(chave.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
            troca.sendResponseHeaders(200, corpo.length);
            troca.getResponseBody().write(corpo);
            troca.close();
        });
        servidor.start();
    }

    public static ECKey novaChave(String nome) {
        try {
            return new ECKeyGenerator(Curve.P_256).keyID(nome).generate();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    public String endereco() {
        return "http://localhost:" + servidor.getAddress().getPort();
    }

    /** Outra chave, como quando a central sobe de novo. */
    public void reinicia(String nome) {
        chave = novaChave(nome);
    }

    public ECKey chave() {
        return chave;
    }

    public int buscas() {
        return buscas.get();
    }

    public String prova() {
        return prova(chave, d -> { });
    }

    public String prova(ECKey com, Consumer<JWTClaimsSet.Builder> muda) {
        JWTClaimsSet.Builder dados = new JWTClaimsSet.Builder().issuer("central").audience("sala-reembolsos")
                .expirationTime(Date.from(Instant.now().plusSeconds(30)));
        muda.accept(dados);
        SignedJWT prova = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.ES256).keyID(com.getKeyID()).build(), dados.build());
        try {
            prova.sign(new ECDSASigner(com));
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
        return prova.serialize();
    }
}
