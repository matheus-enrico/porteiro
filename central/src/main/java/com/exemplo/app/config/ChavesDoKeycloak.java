package com.exemplo.app.config;

import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.util.DefaultResourceRetriever;
import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.Map;
import tools.jackson.databind.json.JsonMapper;

/**
 * As chaves públicas que conferem a assinatura do crachá. Se o Keycloak parar, as últimas continuam valendo pelo tempo de quem já
 * entrou terminar de usar o crachá, e não mais: uma chave trocada não pode ser aceita para sempre.
 */
final class ChavesDoKeycloak {

    private static final int ESPERA_MS = 2000;
    private static final int TAMANHO_MAXIMO = 64 * 1024;
    /** O crachá vale 5 minutos, e pode ter sido feito quando as chaves guardadas já iam vencer. */
    private static final Duration CRACHA = Duration.ofMinutes(5);
    private static final Duration FOLGA = Duration.ofMinutes(1);

    private ChavesDoKeycloak() {
    }

    /** Pergunta ao Keycloak onde estão as chaves, e confere que quem respondeu é o emissor esperado. */
    static JWKSource<SecurityContext> de(String emissor, Duration guardadas) throws IOException {
        DefaultResourceRetriever rede = new DefaultResourceRetriever(ESPERA_MS, ESPERA_MS, TAMANHO_MAXIMO);
        Map<?, ?> anuncio = JsonMapper.shared().readValue(
                rede.retrieveResource(URI.create(emissor + "/.well-known/openid-configuration").toURL()).getContent(), Map.class);
        if (!emissor.equals(anuncio.get("issuer")) || !(anuncio.get("jwks_uri") instanceof String chaves)) {
            throw new IOException("o anúncio do Keycloak não é o de " + emissor);
        }
        return JWKSourceBuilder.create(URI.create(chaves).toURL(), rede)
                .cache(guardadas.toMillis(), 2L * ESPERA_MS)
                .refreshAheadCache(false)
                .rateLimited(false)
                .outageTolerant(guardadas.plus(CRACHA).plus(FOLGA).toMillis())
                .build();
    }
}
