package com.exemplo.app.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.exemplo.app.PorteiroTeste;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;

/** Reservar, acertar e ver o gasto com o modelo. Aqui o teto é de 30.000 tokens por pessoa por dia. */
class GastosTests extends PorteiroTeste {

    private static final int TETO = 30_000;
    private static final ZoneId FUSO = ZoneId.of("Europe/Lisbon");

    @DynamicPropertySource
    static void regras(DynamicPropertyRegistry propriedades) throws IOException {
        Path arquivo = Files.createTempFile("politicas", ".yaml");
        Files.writeString(arquivo, Files.readString(Path.of("politicas.yaml")).replace("tokens_por_pessoa_por_dia: 100000", "tokens_por_pessoa_por_dia: " + TETO));
        propriedades.add("porteiro.politicas", arquivo::toString);
        usaBancoNovo(propriedades, "gastos");
    }

    private RequestPostProcessor pelo(String pessoa, String equipe) {
        return cracha(pessoa, "assistente", equipe);
    }

    private MockHttpServletResponse interno(String caminho, RequestPostProcessor cracha, String corpo) throws Exception {
        var pedido = post("/interno/gastos" + caminho).header("X-Prova", ENTRADA.prova()).contentType("application/json").content(corpo);
        MockHttpServletResponse resposta = mvc.perform(cracha == null ? pedido : pedido.with(cracha)).andReturn().getResponse();
        resposta.setCharacterEncoding("UTF-8");
        return resposta;
    }

    private static String corpo(String id, int tokens) {
        return "{\"id\":\"" + id + "\",\"modelo\":\"demonstracao\",\"tokens\":" + tokens + "}";
    }

    private MockHttpServletResponse reserva(String pessoa, String id, int tokens) throws Exception {
        return interno("", pelo(pessoa, "gerencia"), corpo(id, tokens));
    }

    private int acerta(String id, int total) throws Exception {
        return interno("/" + id + "/acertar", null, "{\"tokens_entrada\":" + total + ",\"tokens_saida\":0,\"total\":" + total + "}").getStatus();
    }

    private static String novo() {
        return UUID.randomUUID().toString();
    }

    private JsonNode hoje(String pessoa) throws Exception {
        MockHttpServletResponse resposta = painel("/api/gastos/hoje", pessoa, "gerencia");
        assertThat(resposta.getStatus()).isEqualTo(200);
        return json.readTree(resposta.getContentAsString());
    }

    private JsonNode gastos(String filtros) throws Exception {
        MockHttpServletResponse resposta = painel("/api/gastos" + filtros, "carla", "auditoria");
        assertThat(resposta.getStatus()).as(resposta.getContentAsString()).isEqualTo(200);
        return json.readTree(resposta.getContentAsString());
    }

    private void gastouAntes(String pessoa, LocalDate dia, int tokens) {
        banco().sql("insert into gastos_do_dia (pessoa, dia, tokens, chamadas, sem_acerto) values (:p, :d, :t, 3, 0)")
                .param("p", pessoa).param("d", dia).param("t", tokens).update();
    }

    @Test
    void aReservaViraOGastoRealUmaVezSo() throws Exception {
        String bruno = pessoaNova("bruno");
        String id = novo();
        assertThat(reserva(bruno, id, 5_000).getStatus()).isEqualTo(200);
        assertThat(hoje(bruno).path("tokens").asInt()).isEqualTo(5_000);
        assertThat(hoje(bruno).path("estimado").asBoolean()).isTrue();

        assertThat(juntas(Collections.nCopies(10, () -> acerta(id, 700)))).containsOnly(204);
        assertThat(hoje(bruno).path("tokens").asInt()).isEqualTo(700);
        assertThat(hoje(bruno).path("estimado").asBoolean()).isFalse();
        assertThat(hoje(bruno).path("teto").asInt()).isEqualTo(TETO);
        // Um segundo acerto, com outro número, também não muda nada.
        assertThat(acerta(id, 9_000)).isEqualTo(204);
        assertThat(hoje(bruno).path("tokens").asInt()).isEqualTo(700);
        assertThat(acerta(novo(), 1)).isEqualTo(404);
    }

    @Test
    void oGastoGuardaQuemQuandoQuantoEQualModelo() throws Exception {
        String bruno = pessoaNova("bruno");
        String id = novo();
        reserva(bruno, id, 5_000);
        interno("/" + id + "/acertar", null, "{\"tokens_entrada\":600,\"tokens_saida\":90,\"total\":700}");
        Map<String, Object> linha = banco().sql("select * from gastos where id = :id::uuid").param("id", id).query().singleRow();
        assertThat(linha).containsEntry("pessoa", bruno).containsEntry("ia", "assistente").containsEntry("modelo", "demonstracao")
                .containsEntry("reservados", 5_000).containsEntry("tokens_entrada", 600).containsEntry("tokens_saida", 90)
                .containsEntry("total", 700).containsEntry("situacao", "acertado");
        assertThat(linha.get("criado_em")).isNotNull();
        assertThat(linha.get("acertado_em")).isNotNull();
    }

    @Test
    void aReservaVoltaInteiraEOGastoRealPodePassarDela() throws Exception {
        String bruno = pessoaNova("bruno");
        String recusada = novo();
        reserva(bruno, recusada, 20_000);
        assertThat(acerta(recusada, 0)).isEqualTo(204);
        assertThat(hoje(bruno).path("tokens").asInt()).isZero();
        String maior = novo();
        assertThat(reserva(bruno, maior, 100).getStatus()).isEqualTo(200);
        assertThat(acerta(maior, 150)).isEqualTo(204);
        assertThat(hoje(bruno).path("tokens").asInt()).isEqualTo(150);
    }

    @Test
    void tetoNuncaPassaComChamadasJuntas() throws Exception {
        String bruno = pessoaNova("bruno");
        List<Callable<Integer>> vinte = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            vinte.add(() -> reserva(bruno, novo(), 4_000).getStatus());
        }
        List<Integer> codigos = juntas(vinte);
        assertThat(codigos.stream().filter(c -> c == 200)).hasSize(7);
        assertThat(codigos.stream().filter(c -> c == 429)).hasSize(13);
        assertThat(hoje(bruno).path("tokens").asInt()).isEqualTo(28_000);
        assertThat(banco().sql("select count(*) from gastos where pessoa = :p").param("p", bruno).query(Integer.class).single()).isEqualTo(7);
        // Cabe exatamente até o teto, e nem um a mais.
        assertThat(reserva(bruno, novo(), 2_001).getStatus()).isEqualTo(429);
        assertThat(reserva(bruno, novo(), 2_000).getStatus()).isEqualTo(200);
    }

    /** Reservas e acertos sorteados, juntos: a soma do dia é sempre a das chamadas, e nunca passa do teto. */
    @Test
    void aSomaDoDiaESempreADasChamadas() throws Exception {
        long semente = System.nanoTime();
        Random sorteio = new Random(semente);
        String bruno = pessoaNova("bruno");
        for (int rodada = 0; rodada < 25; rodada++) {
            List<Callable<Integer>> passos = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                String id = novo();
                int reservados = 1 + sorteio.nextInt(9_000);
                int real = sorteio.nextInt(reservados + 1);
                boolean some = sorteio.nextInt(12) == 0;
                passos.add(() -> {
                    int codigo = reserva(bruno, id, reservados).getStatus();
                    return codigo == 200 && !some ? acerta(id, real / 20) : codigo;
                });
            }
            juntas(passos);
            int soma = hoje(bruno).path("tokens").asInt();
            assertThat(soma).as("semente " + semente).isLessThanOrEqualTo(TETO).isEqualTo(banco()
                    .sql("select coalesce(sum(case situacao when 'acertado' then total else reservados end), 0) from gastos where pessoa = :p")
                    .param("p", bruno).query(Integer.class).single());
        }
    }

    @Test
    void quemChegouAoTetoSabeQuandoVoltaENoDiaSeguintePodeDeNovo() throws Exception {
        String bruno = pessoaNova("bruno");
        LocalDate hoje = LocalDate.now(FUSO);
        gastouAntes(bruno, hoje.minusDays(1), TETO);
        assertThat(reserva(bruno, novo(), 100).getStatus()).isEqualTo(200);

        MockHttpServletResponse demais = reserva(bruno, novo(), TETO);
        assertThat(demais.getStatus()).isEqualTo(429);
        JsonNode corpo = json.readTree(demais.getContentAsString());
        assertThat(corpo.path("motivo").asString()).isEqualTo("teto_do_dia");
        assertThat(OffsetDateTime.parse(corpo.path("volta_em").asString())).isEqualTo(hoje.plusDays(1).atStartOfDay(FUSO).toOffsetDateTime());
    }

    @Test
    void oMesmoIdNaoReservaDuasVezes() throws Exception {
        String bruno = pessoaNova("bruno");
        String id = novo();
        assertThat(reserva(bruno, id, 100).getStatus()).isEqualTo(200);
        assertThat(reserva(bruno, id, 100).getStatus()).isEqualTo(409);
        assertThat(hoje(bruno).path("tokens").asInt()).isEqualTo(100);
    }

    @Test
    void soReservaQuemTemAlgumaAcaoLiberadaParaOAssistente() throws Exception {
        assertThat(interno("", pelo(pessoaNova("ana"), "suporte"), corpo(novo(), 100)).getStatus()).isEqualTo(200);
        String carla = pessoaNova("carla");
        for (RequestPostProcessor cracha : List.of(pelo(carla, "auditoria"), pelo(carla, "inventada"), cracha(carla, "assistente"),
                cracha(carla, "assistente", "suporte", "gerencia"), cracha(carla, "claude-code", "gerencia"))) {
            MockHttpServletResponse resposta = interno("", cracha, corpo(novo(), 100));
            assertThat(resposta.getStatus()).isEqualTo(403);
            assertThat(motivo(resposta)).isEqualTo("sem_permissao");
        }
        assertThat(banco().sql("select count(*) from gastos where pessoa = :p").param("p", carla).query(Integer.class).single()).isZero();
    }

    private String motivo(MockHttpServletResponse resposta) throws Exception {
        return json.readTree(resposta.getContentAsString()).path("motivo").asString();
    }

    @Test
    void oBloqueioValeNaReservaSeguinteEDizDeQuemE() throws Exception {
        String bruno = pessoaNova("bruno");
        assertThat(reserva(bruno, novo(), 100).getStatus()).isEqualTo(200);
        bloqueia("pessoa", bruno);
        MockHttpServletResponse dele = reserva(bruno, novo(), 100);
        assertThat(dele.getStatus()).isEqualTo(403);
        assertThat(motivo(dele)).isEqualTo("pessoa_bloqueada");

        String marta = pessoaNova("marta");
        try {
            bloqueia("ia", "assistente");
            assertThat(motivo(reserva(marta, novo(), 100))).isEqualTo("ia_bloqueada");
            // Só a IA parou: a pessoa continua no painel.
            assertThat(hoje(marta).path("tokens").asInt()).isZero();
        } finally {
            desbloqueia("assistente");
        }
        String ana = pessoaNova("ana");
        try {
            bloqueia("ferramenta", "consultar_pedido");
            assertThat(motivo(interno("", pelo(ana, "suporte"), corpo(novo(), 100)))).isEqualTo("ferramenta_bloqueada");
            assertThat(reserva(marta, novo(), 100).getStatus()).isEqualTo(200);
        } finally {
            desbloqueia("consultar_pedido");
        }
    }

    @Test
    void soAEntradaReservaEAcertaESempreComOCrachaDaPessoa() throws Exception {
        String bruno = pessoaNova("bruno");
        var semProva = mvc.perform(post("/interno/gastos").with(pelo(bruno, "gerencia")).contentType("application/json").content(corpo(novo(), 100)));
        assertThat(semProva.andReturn().getResponse().getStatus()).isEqualTo(403);
        assertThat(motivo(semProva.andReturn().getResponse())).isEqualTo("sem_permissao");
        var acerto = mvc.perform(post("/interno/gastos/" + novo() + "/acertar").contentType("application/json").content("{}"));
        assertThat(acerto.andReturn().getResponse().getStatus()).isEqualTo(403);
        assertThat(interno("", null, corpo(novo(), 100)).getStatus()).isEqualTo(401);
        MockHttpServletResponse peloPainel = interno("", cracha(bruno, "painel", "gerencia"), corpo(novo(), 100));
        assertThat(peloPainel.getStatus()).isEqualTo(403);
        assertThat(motivo(peloPainel)).isEqualTo("sem_permissao");
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "[]", "{}", "{\"id\":\"x\",\"modelo\":\"m\",\"tokens\":1}", "{\"id\":\"6d6b7a52-58c7-4c57-9c0f-3b8f4f1f6a11\",\"modelo\":\"m\"}",
        "{\"id\":\"6d6b7a52-58c7-4c57-9c0f-3b8f4f1f6a11\",\"modelo\":\"m\",\"tokens\":0}", "{\"id\":\"6d6b7a52-58c7-4c57-9c0f-3b8f4f1f6a11\",\"modelo\":\"m\",\"tokens\":-5}",
        "{\"id\":\"6d6b7a52-58c7-4c57-9c0f-3b8f4f1f6a11\",\"modelo\":\"\",\"tokens\":5}", "{\"id\":\"6d6b7a52-58c7-4c57-9c0f-3b8f4f1f6a11\",\"modelo\":\"m\\u0000\",\"tokens\":5}",
        "{\"id\":\"6d6b7a52-58c7-4c57-9c0f-3b8f4f1f6a11\",\"modelo\":\"m\",\"tokens\":2000000000}"})
    void reservaForaDoFormatoERecusada(String corpo) throws Exception {
        assertThat(interno("", pelo(pessoaNova("bruno"), "gerencia"), corpo).getStatus()).isEqualTo(400);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"tokens_entrada\":1,\"tokens_saida\":1}", "{\"tokens_entrada\":1,\"tokens_saida\":1,\"total\":-1}",
        "{\"tokens_entrada\":-1,\"tokens_saida\":1,\"total\":1}", "{\"tokens_entrada\":1,\"tokens_saida\":1,\"total\":2000000000}"})
    void acertoForaDoFormatoNaoMudaNada(String corpo) throws Exception {
        String bruno = pessoaNova("bruno");
        String id = novo();
        reserva(bruno, id, 100);
        assertThat(interno("/" + id + "/acertar", null, corpo).getStatus()).isEqualTo(400);
        assertThat(hoje(bruno).path("tokens").asInt()).isEqualTo(100);
    }

    @Test
    void aTelaDeGastosMostraPorDiaEPorPessoaDaMaisNovaParaAMaisAntiga() throws Exception {
        String bruno = pessoaNova("bruno");
        LocalDate hoje = LocalDate.now(FUSO);
        reserva(bruno, novo(), 400);
        gastouAntes(bruno, hoje.minusDays(6), 900);
        gastouAntes(bruno, hoje.minusDays(7), 800);

        JsonNode lida = gastos("?pessoa=" + bruno);
        assertThat(lida.path("linhas")).extracting(l -> l.path("dia").asString()).containsExactly(hoje.toString(), hoje.minusDays(6).toString());
        assertThat(json.convertValue(lida.path("linhas").get(0), LinkedHashMap.class)).isEqualTo(Map.of("dia", hoje.toString(), "pessoa", bruno,
                "nome", bruno + " Teste", "equipe", "gerencia", "chamadas", 1, "tokens", 400, "estimado", true));
        assertThat(lida.path("linhas").get(1).path("estimado").asBoolean()).isFalse();
        assertThat(lida.path("teto").asInt()).isEqualTo(TETO);
        assertThat(lida.path("mais").asBoolean()).isFalse();
        assertThat(lida.path("hoje").path("pessoas").asInt()).isPositive();
        assertThat(lida.path("hoje").path("tokens").asInt()).isGreaterThanOrEqualTo(400);
        assertThat(gastos("?dias=8&pessoa=" + bruno).path("linhas")).hasSize(3);
    }

    @Test
    void cadaTelaSoAbreParaASuaEquipe() throws Exception {
        assertThat(painel("/api/gastos", pessoaNova("bruno"), "gerencia").getStatus()).isEqualTo(200);
        assertThat(painel("/api/gastos/hoje", pessoaNova("ana"), "suporte").getStatus()).isEqualTo(200);
        for (MockHttpServletResponse resposta : List.of(painel("/api/gastos", "ana", "suporte"), painel("/api/gastos", "elisa", "direcao"),
                painel("/api/gastos/hoje", "carla", "auditoria"))) {
            assertThat(resposta.getStatus()).isEqualTo(403);
            assertThat(motivo(resposta)).isEqualTo("sem_permissao");
        }
        String telas = painel("/api/eu", pessoaNova("bruno"), "gerencia").getContentAsString();
        assertThat(json.readTree(telas).path("telas")).extracting(JsonNode::asString).containsExactly("assistente", "gastos", "regras");
    }

    /** A gerência não abre o histórico: aqui ela só acha quem já gastou. */
    @Test
    void sugereSoQuemJaGastouESoParaQuemAbreATela() throws Exception {
        String gastou = pessoaNova("zulmira");
        String nunca = pessoaNova("zulmira");
        assertThat(painel("/api/gastos/pessoas?comeca=zulmira", nunca, "gerencia").getContentAsString()).isEqualTo("[]");
        reserva(gastou, novo(), 100);
        painel("/api/eu", nunca, "gerencia");
        for (String equipe : List.of("auditoria", "gerencia")) {
            assertThat(json.readTree(painel("/api/gastos/pessoas?comeca=ZULM", "x", equipe).getContentAsString()))
                    .extracting(p -> p.path("pessoa").asString()).containsExactly(gastou);
        }
        for (String comeco : List.of("", "?comeca=%25", "?comeca=%20")) {
            assertThat(painel("/api/gastos/pessoas" + comeco, "x", "auditoria").getContentAsString()).isEqualTo("[]");
        }
        assertThat(painel("/api/gastos/pessoas?comeca=%00", "x", "auditoria").getStatus()).isEqualTo(400);
        for (String equipe : List.of("suporte", "direcao", "seguranca")) {
            assertThat(painel("/api/gastos/pessoas?comeca=z", "x", equipe).getStatus()).isEqualTo(403);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"?dias=0", "?dias=x", "?dias=99999", "?pagina=0", "?pagina=-1", "?pagina=2147483647", "?pessoa=%00"})
    void filtroErradoERecusadoComExplicacao(String filtros) throws Exception {
        assertThat(painel("/api/gastos" + filtros, "carla", "auditoria").getStatus()).isEqualTo(400);
    }

    /** Um ano de 100 pessoas, que é o volume do SPEC: cada página sai em menos de 1 segundo. */
    @Test
    void umAnoDeCemPessoasContinuaRapido() throws Exception {
        String marca = pessoaNova("ano");
        banco().sql("insert into gastos_do_dia (pessoa, dia, tokens, chamadas, sem_acerto) select :m || '-' || p, current_date - d, 1000, 5, 0 "
                + "from generate_series(1, 100) p, generate_series(400, 765) d").param("m", marca).update();
        try {
            long inicio = System.nanoTime();
            JsonNode primeira = gastos("?dias=800");
            JsonNode longe = gastos("?dias=800&pagina=700");
            assertThat(gastos("?dias=800&pessoa=" + marca + "-7").path("linhas")).hasSize(50);
            assertThat((System.nanoTime() - inicio) / 1_000_000).isLessThan(3_000);
            assertThat(primeira.path("mais").asBoolean()).isTrue();
            assertThat(longe.path("linhas")).hasSize(50);
        } finally {
            banco().sql("delete from gastos_do_dia where pessoa like :m").param("m", marca + "%").update();
        }
    }
}
