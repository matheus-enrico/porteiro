package com.exemplo.app.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.exemplo.app.KeycloakDeMentira;
import com.exemplo.app.PorteiroTeste;
import com.nimbusds.jose.jwk.RSAKey;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Crachás inventados, cada um com uma chave que ninguém conhece: não podem virar pedidos ao Keycloak nem prender a central. */
class CrachasForjadosTests extends PorteiroTeste {

    private static final KeycloakDeMentira KEYCLOAK = new KeycloakDeMentira();
    private static final RSAKey FALSA = KeycloakDeMentira.novaChave();

    @DynamicPropertySource
    static void emissor(DynamicPropertyRegistry propriedades) {
        propriedades.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", KEYCLOAK::emissor);
    }

    @BeforeEach
    void comAsChavesGuardadas() throws Exception {
        assertThat(entra(KEYCLOAK.assinado(d -> d.audience("central-painel").claim("azp", "painel")))).isEqualTo(200);
    }

    @AfterEach
    void solta() {
        KEYCLOAK.trava(false);
    }

    @AfterAll
    static void para() {
        KEYCLOAK.para();
    }

    @Test
    void naoViramUmaBuscaCadaUm() throws Exception {
        int antes = KEYCLOAK.buscasDeChaves();
        for (int i = 0; i < 20; i++) {
            assertThat(entra(forjado("atacante-" + i))).isEqualTo(401);
        }
        assertThat(KEYCLOAK.buscasDeChaves() - antes).isLessThanOrEqualTo(1);
    }

    @Test
    void comOKeycloakTravadoNaoPrendemACentralNemQuemJaEntrou() throws Exception {
        KEYCLOAK.trava(true);
        int antes = KEYCLOAK.buscasDeChaves();
        long inicio = System.nanoTime();
        for (int i = 0; i < 3; i++) {
            assertThat(entra(forjado("travado-" + i))).isEqualTo(401);
        }
        assertThat(entra(KEYCLOAK.assinado(d -> d.audience("central-painel").claim("azp", "painel")))).isEqualTo(200);
        assertThat(KEYCLOAK.buscasDeChaves() - antes).isLessThanOrEqualTo(1);
        assertThat((System.nanoTime() - inicio) / 1_000_000).isLessThan(3500);
    }

    private static String forjado(String nome) throws Exception {
        return KEYCLOAK.assinado(new RSAKey.Builder(FALSA).keyID(nome).build(), d -> d.audience("central-painel").claim("azp", "painel"));
    }

    private int entra(String cracha) throws Exception {
        return mvc.perform(get("/api/eu").header("Authorization", "Bearer " + cracha)).andReturn().getResponse().getStatus();
    }
}
