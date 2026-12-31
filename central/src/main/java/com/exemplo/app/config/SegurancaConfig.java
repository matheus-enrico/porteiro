package com.exemplo.app.config;

import com.exemplo.app.controller.RecusaDeCracha;
import com.exemplo.app.service.ProvaDaEntradaService;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.ObjectPostProcessor;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AuthenticationEntryPointFailureHandler;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.NegatedRequestMatcher;

@Configuration
class SegurancaConfig {

    @Bean
    SecurityFilterChain portas(HttpSecurity http, RecusaDeCracha recusa, Converter<Jwt, AbstractAuthenticationToken> papeis,
            ProvaDaEntradaService provas) throws Exception {
        AuthenticationEntryPointFailureHandler falha = new AuthenticationEntryPointFailureHandler(recusa);
        falha.setRethrowAuthenticationServiceException(false);
        return http
                // O Spring anuncia sozinho onde entrar. Quem diz isso à IA é a entrada: aqui o endereço não existe.
                .securityMatcher(new NegatedRequestMatcher(PathPatternRequestMatcher.withDefaults().matcher("/.well-known/**")))
                .addFilterBefore(new SoDaEntrada(provas, recusa), BearerTokenAuthenticationFilter.class)
                // Não há cookie: cada pedido traz o crachá no cabeçalho, e outro site não consegue mandá-lo.
                .csrf(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/mcp", "/mcp/**", "/interno/gastos").hasRole("IA")
                        .requestMatchers("/api", "/api/**").hasRole("PAINEL")
                        // O resto é /saude, /interno, que já exigiu a prova e só na reserva precisa da pessoa, ou não existe e responde 404.
                        .anyRequest().permitAll())
                .exceptionHandling(e -> e.authenticationEntryPoint(recusa).accessDeniedHandler(recusa))
                .oauth2ResourceServer(o -> o
                        .jwt(j -> j.jwtAuthenticationConverter(papeis))
                        .authenticationEntryPoint(recusa)
                        .accessDeniedHandler(recusa)
                        .withObjectPostProcessor(new ObjectPostProcessor<BearerTokenAuthenticationFilter>() {
                            @Override
                            public <O extends BearerTokenAuthenticationFilter> O postProcess(O filtro) {
                                filtro.setAuthenticationFailureHandler(falha);
                                return filtro;
                            }
                        }))
                .build();
    }

    /** Antes de tudo, até do crachá: corpo grande demais nem é lido. */
    @Bean
    FilterRegistrationBean<TamanhoDoCorpo> tamanhoDoCorpo() {
        FilterRegistrationBean<TamanhoDoCorpo> filtro = new FilterRegistrationBean<>(new TamanhoDoCorpo());
        filtro.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return filtro;
    }
}
