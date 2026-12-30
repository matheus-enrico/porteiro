package com.exemplo.app;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import tools.jackson.databind.json.JsonMapper;

/** Entra pela tela do Keycloak, com PKCE, como o Claude Code e o painel fazem. Nenhum cliente aceita senha direto. */
public final class LoginNoKeycloak {

    private static final HttpClient HTTP = HttpClient.newHttpClient();

    private LoginNoKeycloak() {
    }

    public static String cracha(String emissor, String pessoa, String cliente) throws Exception {
        String volta = "painel".equals(cliente) ? "http://localhost:3000/entrar/volta" : "http://localhost:45454/callback";
        String prova = UUID.randomUUID() + "-" + UUID.randomUUID();
        String desafio = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(MessageDigest.getInstance("SHA-256").digest(prova.getBytes(StandardCharsets.US_ASCII)));
        HttpResponse<String> tela = HTTP.send(HttpRequest.newBuilder(URI.create(emissor + "/protocol/openid-connect/auth?" + formulario(Map.of(
                "client_id", cliente, "response_type", "code", "scope", "openid", "redirect_uri", volta,
                "code_challenge", desafio, "code_challenge_method", "S256")))).build(), HttpResponse.BodyHandlers.ofString());
        String cookies = tela.headers().allValues("set-cookie").stream().map(c -> c.split(";")[0]).collect(Collectors.joining("; "));
        String destino = envia(acha("action=\"([^\"]+)\"", tela.body()).replace("&amp;", "&"), cookies, Map.of("username", pessoa, "password", pessoa))
                .headers().firstValue("location").orElseThrow();
        String troca = envia(emissor + "/protocol/openid-connect/token", "", Map.of("grant_type", "authorization_code", "client_id", cliente,
                "code", acha("[?&]code=([^&]+)", destino), "redirect_uri", volta, "code_verifier", prova)).body();
        return JsonMapper.builder().build().readTree(troca).path("access_token").asString();
    }

    /** O cliente admin-cli já vem com o Keycloak, e não tem nada a ver com o Porteiro. */
    public static String crachaDeOutroSistema(String emissor, String pessoa) throws Exception {
        String troca = envia(emissor + "/protocol/openid-connect/token", "",
                Map.of("grant_type", "password", "client_id", "admin-cli", "username", pessoa, "password", pessoa)).body();
        return JsonMapper.builder().build().readTree(troca).path("access_token").asString();
    }

    private static HttpResponse<String> envia(String endereco, String cookies, Map<String, String> campos) throws Exception {
        return HTTP.send(HttpRequest.newBuilder(URI.create(endereco)).header("Cookie", cookies).header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(formulario(campos))).build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String acha(String padrao, String texto) {
        Matcher achado = Pattern.compile(padrao).matcher(texto);
        if (!achado.find()) {
            throw new IllegalStateException("não achei " + padrao);
        }
        return achado.group(1);
    }

    private static String formulario(Map<String, String> campos) {
        return campos.entrySet().stream().map(c -> c.getKey() + "=" + URLEncoder.encode(c.getValue(), StandardCharsets.UTF_8)).collect(Collectors.joining("&"));
    }
}
