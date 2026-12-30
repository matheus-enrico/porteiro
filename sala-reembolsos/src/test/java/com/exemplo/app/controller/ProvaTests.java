package com.exemplo.app.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.exemplo.app.CentralDeMentira;
import com.exemplo.app.SalaTeste;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import java.time.Instant;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.annotation.DirtiesContext;

/** Cada teste conta as buscas da chave desde o começo: por isso a aplicação é nova em cada um. */
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_EACH_TEST_METHOD)
class ProvaTests extends SalaTeste {

    /** Regra 6 de nunca.txt. A outra metade está na sala-pedidos. */
    @Test
    void salaSoObedeceACentral() throws Exception {
        ECKey certa = CENTRAL.chave();
        Map<String, String> provas = new LinkedHashMap<>();
        provas.put("sem prova", null);
        provas.put("vazia", "");
        provas.put("texto qualquer", "a.b.c");
        provas.put("vencida", CENTRAL.prova(certa, d -> d.expirationTime(Date.from(Instant.now().minusSeconds(1)))));
        provas.put("sem prazo", CENTRAL.prova(certa, d -> d.expirationTime(null)));
        provas.put("prazo longo demais", CENTRAL.prova(certa, d -> d.expirationTime(Date.from(Instant.now().plusSeconds(3600)))));
        provas.put("feita para a outra sala", CENTRAL.prova(certa, d -> d.audience("sala-pedidos")));
        provas.put("feita para as duas", CENTRAL.prova(certa, d -> d.audience(List.of("sala-pedidos", "sala-reembolsos"))));
        provas.put("sem destino", CENTRAL.prova(certa, d -> d.audience((String) null)));
        provas.put("feita por outro programa", CENTRAL.prova(certa, d -> d.issuer("entrada")));
        provas.put("falsa, com o nome da chave certa", CENTRAL.prova(CentralDeMentira.novaChave(certa.getKeyID()), d -> { }));
        provas.put("falsa, com outra chave", CENTRAL.prova(CentralDeMentira.novaChave("outra"), d -> { }));
        provas.put("sem assinatura", new PlainJWT(SignedJWT.parse(CENTRAL.prova()).getJWTClaimsSet()).serialize());

        for (Map.Entry<String, String> caso : provas.entrySet()) {
            UUID id = UUID.randomUUID();
            long pedido = pedidoNovo();
            assertThat(envia("/pagamentos", caso.getValue(), corpo(id, pedido, "50.00", "480.00")).getStatus()).as(caso.getKey()).isEqualTo(401);
            assertThat(envia("/pagamentos", caso.getValue(), "{").getStatus()).as(caso.getKey() + ", corpo errado").isEqualTo(401);
            assertThat(envia("/pagamentos/" + id + "/encerrar", caso.getValue(), null).getStatus()).as(caso.getKey()).isEqualTo(401);
            assertThat(guardados(id)).as(caso.getKey()).isZero();
        }
        // O crachá de uma pessoa, nem o da direção, serve no lugar da prova.
        assertThat(mvc.perform(post("/pagamentos").header("Authorization", "Bearer " + CENTRAL.prova()).contentType("application/json")
                .content(corpo(UUID.randomUUID(), pedidoNovo(), "50.00", "480.00"))).andReturn().getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    void aCentralReiniciadaFuncionaNaChamadaSeguinte() throws Exception {
        assertThat(encerra(UUID.randomUUID())).startsWith("200");
        CENTRAL.reinicia("k" + UUID.randomUUID());
        assertThat(encerra(UUID.randomUUID())).startsWith("200");
    }

    @Test
    void provasInventadasNaoViramUmAtaqueACentral() throws Exception {
        int antes = CENTRAL.buscas();
        for (int i = 0; i < 20; i++) {
            String falsa = CENTRAL.prova(CentralDeMentira.novaChave("falsa" + i), d -> { });
            assertThat(envia("/pagamentos/" + UUID.randomUUID() + "/encerrar", falsa, null).getStatus()).isEqualTo(401);
        }
        assertThat(CENTRAL.buscas() - antes).isLessThanOrEqualTo(2);
        // A chave que já se conhece continua valendo no meio do ataque.
        assertThat(encerra(UUID.randomUUID())).startsWith("200");
    }
}
