package com.exemplo.app.config;

import com.exemplo.app.controller.Cracha;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtDecoderInitializationException;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.SupplierJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/** Que crachá vale, e onde. Quem assina é o Keycloak, e a central confere tudo de novo a cada pedido. */
@Configuration
class Crachas {

    private static final String PAINEL = "painel";

    private final List<String> destinosIa;
    private final List<String> destinosPainel;

    /** A IA entra pela entrada, e o painel fala com a central. Com "resource" no pedido de login, o destino do crachá é o endereço. Sem ele, é o nome do servidor no Keycloak. */
    Crachas(@Value("${porteiro.entrada}") String entrada, @Value("${porteiro.url}") String url) {
        destinosIa = List.of("central-mcp", entrada + "/mcp");
        destinosPainel = List.of("central-painel", url + "/api");
    }

    /** Só procura o Keycloak no primeiro crachá: a central inicia mesmo com ele parado. */
    @Bean
    JwtDecoder leitorDeCracha(@Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String emissor,
            @Value("${porteiro.keycloak-por-dentro}") String endereco,
            @Value("${porteiro.chaves-guardadas}") Duration guardadas) {
        SupplierJwtDecoder preguicoso = new SupplierJwtDecoder(() -> {
            NimbusJwtDecoder leitor = NimbusJwtDecoder.withJwkSource(chaves(emissor, endereco, guardadas)).build();
            leitor.setJwtValidator(conferencias(emissor));
            return leitor;
        });
        return cracha -> {
            try {
                return preguicoso.decode(cracha);
            } catch (JwtDecoderInitializationException e) {
                // Sem isto, viraria erro interno. Assim é "login fora do ar", e o próximo crachá tenta de novo.
                throw new JwtException("não consegui as chaves do Keycloak", e);
            }
        };
    }

    private static JWKSource<SecurityContext> chaves(String emissor, String endereco, Duration guardadas) {
        try {
            return ChavesDoKeycloak.de(emissor, endereco, guardadas);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private OAuth2TokenValidator<Jwt> conferencias(String emissor) {
        return new DelegatingOAuth2TokenValidator<>(
                // Sem folga: a de fábrica deixaria o crachá valer 1 minuto além do prazo.
                exige("vencido", new JwtTimestampValidator(Duration.ZERO)),
                exige("de outro emissor", j -> resultado(emissor.equals(j.getClaimAsString("iss")))),
                exige("feito para outro sistema", j -> resultado(serve(j, destinosIa) || serve(j, destinosPainel))),
                exige("sem prazo ou sem pessoa", j -> resultado(j.getExpiresAt() != null && Cracha.completo(j))));
    }

    /** O papel diz onde o crachá serve: IA só em /mcp, painel só em /api. */
    @Bean
    Converter<Jwt, AbstractAuthenticationToken> papeis() {
        return cracha -> {
            boolean doPainel = PAINEL.equals(cracha.getClaimAsString("azp"));
            String papel = "ROLE_NENHUM";
            if (doPainel && serve(cracha, destinosPainel)) {
                papel = "ROLE_PAINEL";
            } else if (!doPainel && serve(cracha, destinosIa)) {
                papel = "ROLE_IA";
            }
            return new JwtAuthenticationToken(cracha, AuthorityUtils.createAuthorityList(papel));
        };
    }

    private static boolean serve(Jwt cracha, List<String> destinos) {
        return cracha.getAudience() != null && cracha.getAudience().stream().anyMatch(destinos::contains);
    }

    private static OAuth2TokenValidatorResult resultado(boolean certo) {
        return certo ? OAuth2TokenValidatorResult.success() : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"));
    }

    /** Troca o motivo em inglês por um que a auditoria entende. */
    private static OAuth2TokenValidator<Jwt> exige(String motivo, OAuth2TokenValidator<Jwt> conferencia) {
        return cracha -> conferencia.validate(cracha).hasErrors()
                ? OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", motivo, null)) : OAuth2TokenValidatorResult.success();
    }
}
