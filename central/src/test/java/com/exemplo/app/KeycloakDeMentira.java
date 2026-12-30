package com.exemplo.app;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Responde só o que a central pergunta ao Keycloak, e assina o que o de verdade nunca assinaria. Também pode sair do ar. */
public final class KeycloakDeMentira {

    private final AtomicInteger buscasDeChaves = new AtomicInteger();
    private volatile RSAKey chave = novaChave();
    private final HttpServer servidor;
    private volatile boolean fora;
    private volatile boolean travado;

    private final String nome;

    public KeycloakDeMentira() {
        this(null);
    }

    /** O nome que ele dá a si mesmo, quando não é o endereço por onde a central o acha. */
    public KeycloakDeMentira(String nome) {
        this.nome = nome;
        try {
            servidor = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        servidor.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        responde("/.well-known/openid-configuration", () -> "{\"issuer\":\"" + emissor() + "\",\"jwks_uri\":\"" + endereco() + "/chaves\"}");
        responde("/chaves", () -> {
            buscasDeChaves.incrementAndGet();
            return new JWKSet(chave.toPublicJWK()).toString();
        });
        servidor.start();
    }

    public static RSAKey novaChave() {
        return novaChave("chave");
    }

    public static RSAKey novaChave(String nome) {
        try {
            return new RSAKeyGenerator(2048).keyID(nome).generate();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    public String emissor() {
        return nome == null ? endereco() : nome;
    }

    public String endereco() {
        return "http://localhost:" + servidor.getAddress().getPort();
    }

    public void sai(boolean doAr) {
        fora = doAr;
    }

    /** Aceita a conexão e demora mais do que a central espera. */
    public void trava(boolean sim) {
        travado = sim;
    }

    /** Passa a assinar com outra chave, e devolve a que valia. */
    public RSAKey troca(RSAKey nova) {
        RSAKey antiga = chave;
        chave = nova;
        return antiga;
    }

    public int buscasDeChaves() {
        return buscasDeChaves.get();
    }

    public void para() {
        servidor.stop(0);
    }

    private void responde(String caminho, Supplier<String> corpo) {
        servidor.createContext(caminho, troca -> {
            byte[] bytes = corpo.get().getBytes(StandardCharsets.UTF_8);
            if (travado) {
                demora();
            }
            troca.getResponseHeaders().add("Content-Type", "application/json");
            troca.sendResponseHeaders(fora ? 503 : 200, bytes.length);
            troca.getResponseBody().write(bytes);
            troca.close();
        });
    }

    private static void demora() {
        try {
            Thread.sleep(5000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Os dados de um crachá bom, da Ana pelo Claude Code. */
    public JWTClaimsSet.Builder certo() {
        return new JWTClaimsSet.Builder().issuer(emissor()).audience("central-mcp").subject("1").claim("azp", "claude-code")
                .claim("preferred_username", "ana").claim("name", "Ana Prado").claim("equipes", List.of("suporte"))
                .issueTime(Date.from(Instant.now().minusSeconds(600))).expirationTime(Date.from(Instant.now().plusSeconds(300)));
    }

    public String assinado(Consumer<JWTClaimsSet.Builder> muda) throws JOSEException {
        return assinado(chave, muda);
    }

    public String assinado(RSAKey com, Consumer<JWTClaimsSet.Builder> muda) throws JOSEException {
        JWTClaimsSet.Builder dados = certo();
        muda.accept(dados);
        SignedJWT cracha = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(com.getKeyID()).build(), dados.build());
        cracha.sign(new RSASSASigner(com));
        return cracha.serialize();
    }
}
