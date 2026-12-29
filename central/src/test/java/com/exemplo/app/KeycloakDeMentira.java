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
import java.util.function.Consumer;

/** Responde só o que a central pergunta ao Keycloak, e assina o que o de verdade nunca assinaria. Também pode sair do ar. */
public final class KeycloakDeMentira {

    private final RSAKey chave = novaChave();
    private final HttpServer servidor;
    private volatile boolean fora;

    public KeycloakDeMentira() {
        try {
            servidor = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        responde("/.well-known/openid-configuration", "{\"issuer\":\"" + emissor() + "\",\"jwks_uri\":\"" + emissor() + "/chaves\"}");
        responde("/chaves", new JWKSet(chave.toPublicJWK()).toString());
        servidor.start();
    }

    public static RSAKey novaChave() {
        try {
            return new RSAKeyGenerator(2048).keyID("chave").generate();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    public String emissor() {
        return "http://localhost:" + servidor.getAddress().getPort();
    }

    public void sai(boolean doAr) {
        fora = doAr;
    }

    public void para() {
        servidor.stop(0);
    }

    private void responde(String caminho, String corpo) {
        servidor.createContext(caminho, troca -> {
            byte[] bytes = corpo.getBytes(StandardCharsets.UTF_8);
            troca.getResponseHeaders().add("Content-Type", "application/json");
            troca.sendResponseHeaders(fora ? 503 : 200, bytes.length);
            troca.getResponseBody().write(bytes);
            troca.close();
        });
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
        SignedJWT cracha = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("chave").build(), dados.build());
        cracha.sign(new RSASSASigner(com));
        return cracha.serialize();
    }
}
