package com.exemplo.app.config;

import com.nimbusds.jose.KeySourceException;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSelector;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.source.JWKSetBasedJWKSource;
import com.nimbusds.jose.jwk.source.JWKSetCacheRefreshEvaluator;
import com.nimbusds.jose.jwk.source.JWKSetSource;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.jwk.source.RateLimitReachedException;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.util.DefaultResourceRetriever;
import java.io.IOException;
import java.net.Proxy;
import java.net.URI;
import java.time.Duration;
import java.util.List;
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

    /** Com as chaves guardadas por 5 minutos, são no máximo 2 buscas a cada 30 segundos, por mais crachás inventados que cheguem. */
    private static final int JANELAS = 10;

    private ChavesDoKeycloak() {
    }

    /** Pergunta ao Keycloak onde estão as chaves, e confere que quem respondeu é o emissor esperado. O endereço é por onde a central o acha. */
    static JWKSource<SecurityContext> de(String emissor, String endereco, Duration guardadas) throws IOException {
        DefaultResourceRetriever rede = new DefaultResourceRetriever(ESPERA_MS, ESPERA_MS, TAMANHO_MAXIMO);
        rede.setProxy(Proxy.NO_PROXY); // nunca pelo proxy do computador: a chave trocada no caminho valeria como a certa
        Map<?, ?> anuncio = JsonMapper.shared().readValue(
                rede.retrieveResource(URI.create(endereco + "/.well-known/openid-configuration").toURL()).getContent(), Map.class);
        if (!emissor.equals(anuncio.get("issuer")) || !(anuncio.get("jwks_uri") instanceof String chaves)) {
            throw new IOException("o anúncio do Keycloak não é o de " + emissor);
        }
        JWKSource<SecurityContext> fonte = JWKSourceBuilder.create(URI.create(chaves).toURL(), rede)
                .cache(guardadas.toMillis(), 2L * ESPERA_MS)
                .refreshAheadCache(false)
                .rateLimited(guardadas.toMillis() / JANELAS)
                .outageTolerant(guardadas.plus(CRACHA).plus(FOLGA).toMillis())
                .build();
        JWKSetSource<SecurityContext> chavesGuardadas = ((JWKSetBasedJWKSource<SecurityContext>) fonte).getJWKSetSource();
        return (seletor, contexto) -> procura(chavesGuardadas, seletor, contexto);
    }

    /**
     * Chave desconhecida pode ser uma troca no Keycloak, e vale perguntar de novo. Se já se perguntou demais, o crachá é recusado como
     * falso. Já sem nenhuma chave guardada o erro sobe: aí é o login que está fora do ar.
     */
    private static List<JWK> procura(JWKSetSource<SecurityContext> chaves, JWKSelector seletor, SecurityContext contexto)
            throws KeySourceException {
        long agora = System.currentTimeMillis();
        JWKSet guardadas = chaves.getJWKSet(JWKSetCacheRefreshEvaluator.noRefresh(), agora, contexto);
        List<JWK> achadas = seletor.select(guardadas);
        if (!achadas.isEmpty()) {
            return achadas;
        }
        try {
            return seletor.select(chaves.getJWKSet(JWKSetCacheRefreshEvaluator.referenceComparison(guardadas), agora, contexto));
        } catch (RateLimitReachedException e) {
            return List.of();
        }
    }
}
