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
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/** Mostra a chave pública e faz as provas, como a entrada de verdade. Também faz as que ela nunca faria. */
public final class EntradaDeMentira {

    private final AtomicInteger buscas = new AtomicInteger();
    private final HttpServer servidor;
    private volatile ECKey chave = novaChave("entrada");

    public EntradaDeMentira() {
        try {
            servidor = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        servidor.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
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

    public int buscas() {
        return buscas.get();
    }

    /** Reiniciou: assina com outra chave, e a de antes deixou de existir. */
    public void reinicia(String nome) {
        chave = novaChave(nome);
    }

    public String prova() {
        return prova(chave, "entrada", "central", 30);
    }

    public String prova(String de, String para, long segundos) {
        return prova(chave, de, para, segundos);
    }

    public static String prova(ECKey com, String de, String para, long segundos) {
        SignedJWT prova = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.ES256).keyID(com.getKeyID()).build(),
                new JWTClaimsSet.Builder().issuer(de).audience(para).expirationTime(Date.from(Instant.now().plusSeconds(segundos))).build());
        try {
            prova.sign(new ECDSASigner(com));
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
        return prova.serialize();
    }
}
