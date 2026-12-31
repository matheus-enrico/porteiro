package com.exemplo.app.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.exemplo.app.EntradaDeMentira;
import com.exemplo.app.PorteiroTeste;
import com.exemplo.app.client.Assinatura;
import com.exemplo.app.service.RecusaService;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** O que só a entrada pode: chamar /mcp, ler o limite e mandar recusas. */
class EntradaTests extends PorteiroTeste {

    private static final String CONSULTA = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":\"consultar_pedido\",\"arguments\":{\"pedido\":120}}}";

    @Autowired
    private Assinatura daCentral;
    @Autowired
    private RecusaService recusas;

    private MockHttpServletResponse com(String prova, MockHttpServletRequestBuilder pedido) throws Exception {
        MockHttpServletResponse resposta = mvc.perform(prova == null ? pedido : pedido.header("X-Prova", prova)).andReturn().getResponse();
        resposta.setCharacterEncoding("UTF-8");
        return resposta;
    }

    private MockHttpServletRequestBuilder consulta(String pessoa) {
        return post("/mcp").with(gerente(pessoa)).contentType("application/json").content(CONSULTA);
    }

    @Test
    void semAProvaDaEntradaOCrachaValidoNaoServeEmMcp() throws Exception {
        String bruno = pessoaNova("bruno");
        String dela = ENTRADA.prova();
        String[] provas = {null, "", "lixo", "a.b.c", dela + "x", daCentral.prova("central"), daCentral.prova("sala-pedidos"),
                ENTRADA.prova("entrada", "sala-pedidos", 30), ENTRADA.prova("central", "central", 30), ENTRADA.prova("entrada", "central", -1),
                ENTRADA.prova("entrada", "central", 3600), EntradaDeMentira.prova(EntradaDeMentira.novaChave("entrada"), "entrada", "central", 30)};
        for (String prova : provas) {
            MockHttpServletResponse resposta = com(prova, consulta(bruno));
            assertThat(resposta.getStatus()).as(prova).isEqualTo(403);
            // É por aqui que a entrada sabe que a recusa foi dela, e não da pessoa.
            assertThat(resposta.getHeader("X-Prova")).isEqualTo("recusada");
        }
        assertThat(historicoDe(bruno)).isEmpty();
        assertThat(com(dela, consulta(bruno)).getContentAsString()).contains("480.00");
    }

    @Test
    void chamarDiretoFicaNoHistorico() throws Exception {
        String origem = pessoaNova("origem");
        com(null, consulta("bruno").with(p -> {
            p.setRemoteAddr(origem);
            return p;
        }));
        assertThat(motivosDe(origem)).containsExactly("Chamada direta, sem passar pela entrada, vindo de " + origem);
    }

    @Test
    void aProvaSozinhaNaoDispensaOCracha() throws Exception {
        assertThat(com(ENTRADA.prova(), post("/mcp").content(CONSULTA)).getStatus()).isEqualTo(401);
    }

    @Test
    void oInternoSoAtendeAEntrada() throws Exception {
        MockHttpServletResponse regras = com(ENTRADA.prova(), get("/interno/regras"));
        assertThat(regras.getStatus()).isEqualTo(200);
        assertThat(regras.getContentAsString()).isEqualTo("{\"chamadas_por_minuto\":60}");

        String lote = lote(UUID.randomUUID().toString(), recusa(agora(), "x", pessoaNova("origem"), null, 1));
        assertThat(com(null, get("/interno/regras")).getStatus()).isEqualTo(403);
        assertThat(com(null, get("/interno/regras").with(cracha("elisa", "painel", "direcao"))).getStatus()).isEqualTo(403);
        assertThat(com(daCentral.prova("central"), get("/interno/regras")).getStatus()).isEqualTo(403);
        assertThat(com(null, post("/interno/recusas").contentType("application/json").content(lote)).getStatus()).isEqualTo(403);
        assertThat(com(null, get("/interno/chaves")).getStatus()).isEqualTo(200);
        // A IA descobre o login na entrada, e não mais aqui.
        assertThat(com(null, get("/.well-known/oauth-protected-resource")).getStatus()).isEqualTo(404);
    }

    @Test
    void asRecusasSomadasViramAPrimeiraNaHoraEUmaLinhaSoNoFimDoMinuto() throws Exception {
        String origem = pessoaNova("origem");
        String ana = pessoaNova("ana");
        String minuto = agora();
        assertThat(manda(lote(UUID.randomUUID().toString(), recusa(minuto, "Crachá recusado: vencido", origem, null, 7),
                recusa(minuto, "Chamadas demais em um minuto", origem, ana, 2)))).isEqualTo(204);
        assertThat(manda(lote(UUID.randomUUID().toString(), recusa(minuto, "Crachá recusado: vencido", origem, null, 5)))).isEqualTo(204);

        assertThat(motivosDe(origem)).containsExactlyInAnyOrder("Crachá recusado: vencido, vindo de " + origem,
                "Chamadas demais em um minuto, vindo de " + origem + " com " + ana + " e codex");
        assertThat(historicoDe(ana).get(0).path("ia").asString()).isEqualTo("codex");

        fechaOMinutoDe(origem);
        assertThat(quantidadesDe(origem)).containsExactlyInAnyOrder(1, 1, 11, 1);
    }

    @Test
    void oMesmoEnvioRepetidoNaoSomaDeNovo() throws Exception {
        String origem = pessoaNova("origem");
        String lote = lote(UUID.randomUUID().toString(), recusa(agora(), "Chamada sem crachá", origem, null, 4));
        assertThat(juntas(Collections.nCopies(10, () -> manda(lote)))).containsOnly(204);
        fechaOMinutoDe(origem);
        assertThat(quantidadesDe(origem)).containsExactlyInAnyOrder(1, 3);
    }

    /** Lembrar para sempre encheria o banco; esquecer cedo demais somaria duas vezes o envio que a entrada repete. */
    @Test
    void oEnvioEEsquecidoDepoisDeSeteDias() throws Exception {
        String novo = UUID.randomUUID().toString();
        String velho = UUID.randomUUID().toString();
        for (String id : List.of(novo, velho)) {
            manda(lote(id, recusa(agora(), "Chamada sem crachá", pessoaNova("origem"), null, 1)));
        }
        chegouHa("6 days 23 hours", novo);
        chegouHa("7 days 1 hour", velho);

        recusas.esqueceEnviosAntigos();

        assertThat(banco().sql("select id::text from envios_de_recusas where id::text in (:ids)").param("ids", List.of(novo, velho))
                .query(String.class).list()).containsExactly(novo);
    }

    /** A central ficou parada: a contagem chega depois, e o histórico diz a hora em que as recusas aconteceram. */
    @Test
    void recusaAtrasadaEntraComAHoraDela() throws Exception {
        String origem = pessoaNova("origem");
        Instant minuto = Instant.now().minus(3, ChronoUnit.HOURS).truncatedTo(ChronoUnit.MINUTES);
        manda(lote(UUID.randomUUID().toString(), recusa(minuto.toString(), "Chamada sem crachá", origem, null, 9)));
        recusas.fechaMinutos();

        assertThat(quantidadesDe(origem)).containsExactly(1, 8);
        assertThat(banco().sql("select count(*) from historico where motivo like :o and quando >= :de and quando < :de + interval '1 minute'")
                .param("o", "%" + origem + "%").param("de", minuto.atOffset(java.time.ZoneOffset.UTC)).query(Integer.class).single()).isEqualTo(2);
    }

    /** O excesso chega depois da virada do minuto. No histórico ele vem depois das chamadas que o causaram, e não some na segunda página. */
    @Test
    void recusaDoUltimoSegundoFicaDepoisDasChamadasDoMesmoMinuto() throws Exception {
        String bia = pessoaNova("bia");
        Instant minuto = Instant.now().minus(3, ChronoUnit.HOURS).truncatedTo(ChronoUnit.MINUTES);
        banco().sql("insert into historico (quando, pessoa, ia, evento, motivo, versao_regras) "
                + "select :de + interval '59.3 seconds' + n * interval '10 milliseconds', :p, 'codex', 'negado', 'sem equipe', 'x' from generate_series(1, 60) n")
                .param("de", minuto.atOffset(java.time.ZoneOffset.UTC)).param("p", bia).update();
        manda(lote(UUID.randomUUID().toString(), recusa(minuto.toString(), "Chamadas demais em um minuto", pessoaNova("origem"), bia, 2)));

        assertThat(historicoDe(bia).get(0).path("motivo").asString()).startsWith("Chamadas demais em um minuto");
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "[]", "{}", "{\"id\":\"x\",\"recusas\":[]}", "{\"id\":\"6d6b7a52-58c7-4c57-9c0f-3b8f4f1f6a11\"}",
        "{\"id\":\"6d6b7a52-58c7-4c57-9c0f-3b8f4f1f6a11\",\"recusas\":[null]}",
        "{\"id\":\"6d6b7a52-58c7-4c57-9c0f-3b8f4f1f6a11\",\"recusas\":[{\"minuto\":\"ontem\",\"motivo\":\"x\",\"origem\":\"y\",\"quantidade\":1}]}",
        "{\"id\":\"6d6b7a52-58c7-4c57-9c0f-3b8f4f1f6a11\",\"recusas\":[{\"minuto\":\"2026-12-30T10:00:00Z\",\"motivo\":\"x\",\"origem\":\"y\",\"quantidade\":0}]}",
        "{\"id\":\"6d6b7a52-58c7-4c57-9c0f-3b8f4f1f6a11\",\"recusas\":[{\"minuto\":\"2999-12-30T10:00:00Z\",\"motivo\":\"x\",\"origem\":\"y\",\"quantidade\":1}]}",
        "{\"id\":\"6d6b7a52-58c7-4c57-9c0f-3b8f4f1f6a11\",\"recusas\":[{\"minuto\":\"2026-12-30T10:00:00Z\",\"origem\":\"y\",\"quantidade\":1}]}",
        "{\"id\":\"6d6b7a52-58c7-4c57-9c0f-3b8f4f1f6a11\",\"recusas\":[{\"minuto\":\"2026-12-30T10:00:00Z\",\"motivo\":\"x\",\"origem\":\"y\",\"pessoa\":\"ana\",\"quantidade\":1}]}"})
    void envioForaDoFormatoERecusado(String corpo) throws Exception {
        assertThat(manda(corpo)).isEqualTo(400);
    }

    private static String agora() {
        return Instant.now().truncatedTo(ChronoUnit.MINUTES).toString();
    }

    private static Map<String, Object> recusa(String minuto, String motivo, String origem, String pessoa, int quantidade) {
        Map<String, Object> recusa = new LinkedHashMap<>(Map.of("minuto", minuto, "motivo", motivo, "origem", origem, "quantidade", quantidade));
        if (pessoa != null) {
            recusa.putAll(Map.of("pessoa", pessoa, "ia", "codex"));
        }
        return recusa;
    }

    @SafeVarargs
    private String lote(String id, Map<String, Object>... quais) {
        return json.writeValueAsString(Map.of("id", id, "recusas", List.of(quais)));
    }

    private int manda(String lote) throws Exception {
        return com(ENTRADA.prova(), post("/interno/recusas").contentType("application/json").content(lote)).getStatus();
    }

    private void chegouHa(String tempo, String envio) {
        banco().sql("update envios_de_recusas set recebido_em = now() - :t::interval where id = :id::uuid").param("t", tempo).param("id", envio).update();
    }

    private void fechaOMinutoDe(String origem) {
        banco().sql("update recusas_no_minuto set minuto = minuto - interval '2 minutes' where origem like :o").param("o", origem + "%").update();
        recusas.fechaMinutos();
    }

    private List<String> motivosDe(String origem) {
        return banco().sql("select motivo from historico where motivo like :o order by id").param("o", "%" + origem + "%").query(String.class).list();
    }

    private List<Integer> quantidadesDe(String origem) {
        return banco().sql("select quantidade from historico where motivo like :o order by id").param("o", "%" + origem + "%").query(Integer.class).list();
    }
}
