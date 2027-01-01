package com.exemplo.app.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.exemplo.app.RegrasTeste;
import com.exemplo.app.repository.PropostaRepository;
import java.sql.Connection;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/** SPEC 4.16, aprovar e guardar. */
class AprovarRegrasTests extends RegrasTeste {

    private static final Consumer<ObjectNode> PARA_300 = r -> reembolso(r).put("valor_direto", "300.00");

    @Autowired
    private PropostaRepository propostas;

    @Test
    void comAAprovacaoDeOutraPessoaOLimiteValeNaMesmaHora() throws Exception {
        assertThat(resultado(reembolsa(gerente(bruno), pedidoNovo("480.00"), "250.00"))).isEqualTo("aguardando");
        String antes = regras().at("/versao/resumo").asString();
        String id = muda(PARA_300);
        assertThat(resultado(reembolsa(gerente(bruno), pedidoNovo("480.00"), "250.00"))).isEqualTo("concluído");

        JsonNode agora = regras();
        assertThat(agora.at("/versao/origem").asString()).isEqualTo("tela");
        assertThat(agora.at("/versao/propostaPor").asString()).isEqualTo(bruno + " Teste");
        assertThat(agora.at("/versao/aprovadaPor").asString()).isEqualTo("elisa Teste");
        assertThat(agora.path("proposta").isNull()).isTrue();
        String depois = agora.at("/versao/resumo").asString();
        assertThat(depois).hasSize(12).isNotEqualTo(antes);

        JsonNode caminho = caminhoDa(id);
        assertThat(caminho).extracting(l -> l.path("evento").asString()).containsExactly("regras_propostas", "regras_mudadas");
        assertThat(caminho).extracting(l -> l.path("pessoa").asString()).containsExactly(bruno, "elisa");
        assertThat(caminho).extracting(l -> l.path("versaoRegras").asString()).containsExactly(antes, depois);
        assertThat(caminho.get(0).path("motivo").asString()).isEqualTo("Natal chegou");
        assertThat(caminho.get(1).path("motivo").asString()).isEqualTo("Propostas por " + bruno + ": Natal chegou");
        assertThat(caminho).allSatisfy(l -> assertThat(l.path("mudancas").toString()).contains("valor_direto", "200.00", "300.00", "libera mais"));
        assertThat(historicoDe(bruno)).extracting(l -> l.path("versaoRegras").asString()).startsWith(depois).endsWith(antes);
        assertThat(le(painel("/api/historico?evento=regras_mudadas", "carla", "auditoria")).path("linhas").size()).isPositive();
    }

    /** A regra 10 da seção 7 do SPEC. */
    @Test
    void regraSoMudaComOutraPessoa() throws Exception {
        String corpo = proposta(PARA_300);
        for (String[] ia : new String[][] {{bruno, "gerencia"}, {"elisa", "direcao"}, {"diego", "seguranca"}}) {
            assertThat(mvc.perform(post("/api/regras/propostas").with(cracha(ia[0], "claude-code", ia[1])).contentType("application/json").content(corpo))
                    .andReturn().getResponse().getStatus()).isEqualTo(403);
        }
        // Quem pode aprovar também não aprova a própria.
        String dela = le(propoe(corpo, "elisa", "direcao")).path("id").asString();
        for (String acao : List.of("aprovar", "negar")) {
            MockHttpServletResponse resposta = resolve(dela, acao, "elisa", "direcao");
            assertThat(resposta.getStatus()).isEqualTo(403);
            assertThat(le(resposta).path("motivo").asString()).isEqualTo("sem_permissao");
            assertThat(resolve(dela, acao, bruno, "gerencia").getStatus()).as("a gerência só propõe").isEqualTo(403);
            assertThat(resolve(dela, acao, "carla", "auditoria").getStatus()).isEqualTo(403);
            assertThat(mvc.perform(post("/api/regras/propostas/" + dela + "/" + acao).with(cracha("diego", "claude-code", "seguranca")))
                    .andReturn().getResponse().getStatus()).isEqualTo(403);
        }
        assertThat(situacaoDa(dela)).isEqualTo("aguardando");
        assertThat(limiteDireto()).isEqualTo("200.00");
        assertThat(banco().sql("select count(*) from historico where evento = 'negado' and parametros->>'proposta' = :p").param("p", dela)
                .query(Integer.class).single()).isEqualTo(4);
        // Mesmo com o código errado, o banco recusa.
        assertThatThrownBy(() -> comoACentral("insert into versoes_das_regras (resumo, conteudo, origem, proposta_id, proposta_por, aprovada_por, motivo, mudancas, desde) "
                + "values ('x', '{}', 'tela', gen_random_uuid(), 'elisa', 'elisa', 'x', '[]', now())")).hasMessageContaining("tela_pede_duas_pessoas");
        assertThatThrownBy(() -> comoACentral("update propostas_de_regras set situacao = 'aprovada', resolvida_em = now(), resolvida_por = 'elisa' where id = '" + dela + "'"))
                .hasMessageContaining("ninguem_aprova_a_propria");

        assertThat(resolve(dela, "aprovar", "diego", "seguranca").getStatus()).isEqualTo(200);
        assertThat(limiteDireto()).isEqualTo("300.00");
    }

    private void comoACentral(String sql) {
        SingleConnectionDataSource conexao = new SingleConnectionDataSource(donoDasTabelas().getUrl(), donoDasTabelas().getUsername(), "", true);
        try {
            JdbcClient central = JdbcClient.create(conexao);
            central.sql("set role porteiro_central").update();
            central.sql(sql).update();
        } finally {
            conexao.destroy();
        }
    }

    @Test
    void aVersaoNaoMudaNemSomeComOUsuarioDaCentral() {
        for (String sql : List.of("update versoes_das_regras set motivo = 'outro'", "delete from versoes_das_regras", "truncate versoes_das_regras cascade",
                "update propostas_de_regras set conteudo = '{}'", "delete from propostas_de_regras")) {
            assertThatThrownBy(() -> comoACentral(sql)).as(sql).hasMessageContaining("permission denied");
        }
        assertThatThrownBy(() -> banco().sql("update versoes_das_regras set motivo = 'outro'").update()).hasMessageContaining("não pode ser alterada");
    }

    @Test
    void negarEncerraENadaMudaEOMotivoEOpcional() throws Exception {
        String um = proposto(PARA_300);
        assertThat(envia("/api/regras/propostas/" + um + "/negar", "{\"motivo\":\"Muito alto\"}", "elisa", "direcao").getStatus()).isEqualTo(200);
        assertThat(caminhoDa(um).get(1).path("evento").asString()).isEqualTo("regras_negadas");
        assertThat(caminhoDa(um).get(1).path("motivo").asString()).isEqualTo("Negadas no painel: Muito alto");
        String outro = proposto(PARA_300);
        assertThat(resolve(outro, "negar", "diego", "seguranca").getStatus()).isEqualTo(200);
        assertThat(caminhoDa(outro).get(1).path("mudancas").size()).isEqualTo(1);
        assertThat(limiteDireto()).isEqualTo("200.00");
    }

    /** O serviço confere antes, com a trava. Se um dia não conferir, o banco não pode encerrar a proposta errada. */
    @Test
    void encerrarUmaPropostaNaoMexeNaOutraQueAguarda() throws Exception {
        String aberta = proposto(PARA_300);

        assertThatThrownBy(() -> propostas.resolve(UUID.randomUUID(), "negada", "elisa", null, Instant.now())).hasMessageContaining("já não aguardava");

        assertThat(regras().at("/proposta/id").asString()).isEqualTo(aberta);
    }

    @Test
    void aprovarENegarNoMesmoInstanteDaUmResultadoSo() throws Exception {
        for (int i = 0; i < 6; i++) {
            String novo = (300 + i) + ".00";
            String antes = limiteDireto();
            String id = proposto(r -> reembolso(r).put("valor_direto", novo));
            List<Callable<MockHttpServletResponse>> todos = new ArrayList<>(Collections.nCopies(2, () -> resolve(id, "aprovar", "elisa", "direcao")));
            todos.add(() -> resolve(id, "negar", "diego", "seguranca"));
            todos.add(() -> resolve(id, "retirar", bruno, "gerencia"));
            List<MockHttpServletResponse> respostas = juntas(todos);
            assertThat(respostas).filteredOn(r -> r.getStatus() == 200).hasSize(1);
            String situacao = situacaoDa(id);
            for (MockHttpServletResponse r : respostas) {
                if (r.getStatus() != 200) {
                    assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(409);
                    assertThat(le(r).path("situacao").asString()).isEqualTo(situacao);
                }
            }
            assertThat(limiteDireto()).isEqualTo("aprovada".equals(situacao) ? novo : antes);
            assertThat(caminhoDa(id).size()).isEqualTo(2);
        }
    }

    /** O instante em que cada chamada começou decide: antes do "valendo" pode ser uma regra ou a outra, e depois, só a nova. */
    @Test
    void depoisDoValendoNenhumaChamadaUsaARegraAntiga() throws Exception {
        muda(r -> {
            reembolso(r).put("valor_direto", "300.00");
            r.put("reembolso_direto_por_dia", "1000000");
        });
        String id = proposto(r -> reembolso(r).put("valor_direto", "200.00"));
        AtomicLong valendo = new AtomicLong(Long.MAX_VALUE);
        List<Callable<List<String>>> todos = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            String pessoa = pessoaNova("rita");
            todos.add(() -> {
                List<String> erros = new ArrayList<>();
                int depois = 0;
                while (depois < 3) {
                    long comeco = System.nanoTime();
                    boolean jaValia = comeco > valendo.get();
                    String r = resultado(reembolsa(gerente(pessoa), pedidoNovo("480.00"), "250.00"));
                    depois += jaValia ? 1 : 0;
                    if (jaValia && !"aguardando".equals(r)) {
                        erros.add("começou depois e deu " + r);
                    }
                }
                return erros;
            });
        }
        todos.add(() -> {
            Thread.sleep(300);
            MockHttpServletResponse r = resolve(id, "aprovar", "elisa", "direcao");
            valendo.set(System.nanoTime());
            return r.getStatus() == 200 ? List.of() : List.of("aprovar deu " + r.getStatus());
        });
        assertThat(juntas(todos).stream().flatMap(List::stream)).isEmpty();
        // Cada decisão diz a versão que a tomou, e nenhuma pagou direto com a regra nova.
        String nova = regras().at("/versao/resumo").asString();
        assertThat(banco().sql("select count(*) from historico where evento = 'permitido' and versao_regras = :v and pessoa like 'rita-%' and parametros->>'valor' = '250.00'")
                .param("v", nova).query(Integer.class).single()).isZero();
        assertThat(banco().sql("select count(*) from historico where evento = 'aguardando' and versao_regras = :v and pessoa like 'rita-%'")
                .param("v", nova).query(Integer.class).single()).isGreaterThanOrEqualTo(60);
    }

    @Test
    void seNaoDerParaGravarNoHistoricoARegraNaoMuda() throws Exception {
        String id = proposto(PARA_300);
        banco().sql("alter table historico add constraint sem_mudar check (evento <> 'regras_mudadas') not valid").update();
        try {
            assertThat(resolve(id, "aprovar", "elisa", "direcao").getStatus()).isEqualTo(503);
        } finally {
            banco().sql("alter table historico drop constraint sem_mudar").update();
        }
        assertThat(limiteDireto()).isEqualTo("200.00");
        assertThat(situacaoDa(id)).isEqualTo("aguardando");
        assertThat(banco().sql("select motivo from historico where evento = 'falhou' and parametros->>'proposta' = :p").param("p", id).query(String.class).single())
                .startsWith("Aprovar regras: ");
        assertThat(resolve(id, "aprovar", "elisa", "direcao").getStatus()).isEqualTo(200);
        assertThat(resultado(reembolsa(gerente(bruno), pedidoNovo("480.00"), "250.00"))).isEqualTo("concluído");
    }

    @Test
    void semSaberQueRegrasValemNadaAcontece() throws Exception {
        banco().sql("alter table versoes_das_regras rename to escondidas").update();
        try {
            assertThat(resultado(reembolsa(gerente(bruno), pedidoNovo("480.00"), "10.00"))).isEqualTo("falhou");
            assertThat(painel("/api/regras", "elisa", "direcao").getStatus()).isEqualTo(503);
        } finally {
            banco().sql("alter table escondidas rename to versoes_das_regras").update();
        }
        assertThat(reembolsosPagos(bruno)).isZero();
    }

    @Test
    void bloquearQuemProposCancelaAProposta() throws Exception {
        String id = proposto(PARA_300);
        MockHttpServletResponse bloqueio = envia("/api/bloqueios", "{\"tipo\":\"pessoa\",\"alvo\":\"" + bruno + "\",\"motivo\":\"x\"}", "diego", "seguranca");
        assertThat(le(bloqueio).path("mensagem").asString()).contains("A proposta de regras aberta também foi cancelada.");
        MockHttpServletResponse tarde = resolve(id, "aprovar", "elisa", "direcao");
        assertThat(tarde.getStatus()).isEqualTo(409);
        assertThat(le(tarde).path("situacao").asString()).isEqualTo("cancelada");
        assertThat(limiteDireto()).isEqualTo("200.00");
        assertThat(caminhoDa(id).get(1).path("pessoa").asString()).isEqualTo("diego");
        assertThat(caminhoDa(id).get(1).path("motivo").asString()).isEqualTo("Cancelada pelo bloqueio da pessoa " + bruno);
        desbloqueia(bruno);
        assertThat(situacaoDa(id)).isEqualTo("cancelada");
    }

    /** O bloqueio já cancela a proposta. Se um dia deixar de cancelar, ela ainda assim não vale. */
    @Test
    void aPropostaDeQuemEstaBloqueadoNaoSeAprova() throws Exception {
        String id = proposto(PARA_300);
        banco().sql("insert into bloqueios (id, tipo, alvo, motivo, bloqueado_por, bloqueado_em) values (:i, 'pessoa', :b, 'teste', 'diego', now())")
                .param("i", UUID.randomUUID()).param("b", bruno).update();
        assertThat(resolve(id, "aprovar", "elisa", "direcao").getStatus()).isEqualTo(409);
        assertThat(situacaoDa(id)).isEqualTo("cancelada");
        assertThat(limiteDireto()).isEqualTo("200.00");
    }

    @Test
    void aprovarEsperaAsChamadasEmCurso() throws Exception {
        String id = proposto(PARA_300);
        try (ExecutorService grupo = Executors.newSingleThreadExecutor(); Connection emCurso = donoDasTabelas().getConnection()) {
            emCurso.setAutoCommit(false);
            emCurso.createStatement().execute("select pg_advisory_xact_lock_shared(1, 0)");
            Future<MockHttpServletResponse> aprovacao = grupo.submit(() -> resolve(id, "aprovar", "elisa", "direcao"));
            Thread.sleep(300);
            assertThat(aprovacao.isDone()).isFalse();
            assertThat(limiteDireto()).isEqualTo("200.00");
            emCurso.commit();
            assertThat(aprovacao.get().getStatus()).isEqualTo(200);
        }
        assertThat(limiteDireto()).isEqualTo("300.00");
    }

    @Test
    void quemEstaBloqueadoNaoPropoeNemAprova() throws Exception {
        String corpo = proposta(PARA_300);
        String id = proposto(PARA_300);
        String diretora = pessoaNova("elisa");
        bloqueia("pessoa", diretora);
        MockHttpServletResponse resposta = resolve(id, "aprovar", diretora, "direcao");
        assertThat(resposta.getStatus()).isEqualTo(403);
        assertThat(le(resposta).path("motivo").asString()).isEqualTo("pessoa_bloqueada");
        assertThat(propoe(corpo, diretora, "direcao").getStatus()).isEqualTo(403);
    }

    /** Uma proposta que o código deixou para trás não desfaz a mudança de outra pessoa. */
    @Test
    void sePartiuDeOutraVersaoNaoSeAprova() throws Exception {
        String id = proposto(PARA_300);
        regrasDeAntesValemDeNovo();
        MockHttpServletResponse resposta = resolve(id, "aprovar", "elisa", "direcao");
        assertThat(resposta.getStatus()).isEqualTo(409);
        assertThat(le(resposta).path("motivo").asString()).isEqualTo("regras_mudaram");
        assertThat(limiteDireto()).isEqualTo("200.00");
        assertThat(situacaoDa(id)).isEqualTo("cancelada");
    }

    private void regrasDeAntesValemDeNovo() {
        banco().sql("insert into versoes_das_regras (resumo, conteudo, origem, motivo, mudancas, desde) "
                + "select resumo, conteudo, 'arquivo', 'x', '[]', now() from versoes_das_regras order by numero limit 1").update();
    }

    @Test
    void asMudancasAnterioresVemDe20Em20() throws Exception {
        for (int i = 0; i < 22; i++) {
            regrasDeAntesValemDeNovo();
        }
        muda(PARA_300);
        JsonNode primeira = le(painel("/api/regras/versoes", "diego", "seguranca"));
        assertThat(primeira.path("versoes").size()).isEqualTo(20);
        assertThat(primeira.path("mais").asBoolean()).isTrue();
        JsonNode nova = primeira.at("/versoes/0");
        assertThat(List.of(nova.path("propostaPor").asString(), nova.path("aprovadaPor").asString(), nova.path("motivo").asString()))
                .containsExactly(bruno + " Teste", "elisa Teste", "Natal chegou");
        assertThat(nova.path("mudancas").size()).isEqualTo(1);
        assertThat(primeira.at("/versoes/1/origem").asString()).isEqualTo("arquivo");
        assertThat(primeira.at("/versoes/1/propostaPor").isNull()).isTrue();
        long ultimo = primeira.at("/versoes/19/numero").asLong();
        assertThat(le(painel("/api/regras/versoes?pagina=2", "diego", "seguranca")).at("/versoes/0/numero").asLong()).isLessThan(ultimo);
        assertThat(painel("/api/regras/versoes?pagina=0", "diego", "seguranca").getStatus()).isEqualTo(400);
    }

    @Test
    void aEntradaRecebeAFrequenciaNova() throws Exception {
        muda(r -> r.put("chamadas_por_minuto", 90));
        assertThat(mvc.perform(get("/interno/regras").header("X-Prova", ENTRADA.prova())).andReturn().getResponse().getContentAsString()).contains("90");
        assertThat(UUID.fromString(proposto(r -> r.put("chamadas_por_minuto", 60)))).isNotNull();
    }
}
