package com.exemplo.app.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.exemplo.app.PorteiroTeste;
import com.exemplo.app.service.RecusaService;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

class HistoricoTests extends PorteiroTeste {

    @Autowired
    private JdbcClient daCentral;
    @Autowired
    private RecusaService recusas;

    private JsonNode pagina(String pergunta) throws Exception {
        var resposta = painel("/api/historico?" + pergunta, "carla", "auditoria");
        assertThat(resposta.getStatus()).as(resposta.getContentAsString()).isEqualTo(200);
        return json.readTree(resposta.getContentAsString());
    }

    private static List<Long> ids(JsonNode pagina) {
        List<Long> ids = new ArrayList<>();
        pagina.path("linhas").forEach(l -> ids.add(l.path("id").asLong()));
        return ids;
    }

    private void linhas(String pessoa, int quantas, String haQuanto) {
        banco().sql("insert into historico (quando, pessoa, ia, ferramenta, evento, versao_regras) "
                + "select now() - :ha::interval - n * interval '1 second', :p, 'codex', 'consultar_pedido', 'negado', 'v' from generate_series(1, :q) n")
                .param("ha", haQuanto).param("p", pessoa).param("q", quantas).update();
    }

    @Test
    void cadaLinhaDizTudoSobreADecisao() throws Exception {
        String bruno = pessoaNova("bruno");
        long pedido = pedidoNovo("480.00");
        JsonNode aberta = reembolsa(gerente(bruno), pedido, "300.00");
        JsonNode linha = historicoDe(bruno).get(0);

        assertThat(linha.path("evento").asString()).isEqualTo("aguardando");
        assertThat(linha.path("solicitacao").asString()).isEqualTo(aberta.path("solicitacao").asString());
        assertThat(linha.path("nome").asString()).isEqualTo(bruno + " Teste");
        assertThat(linha.path("equipe").asString()).isEqualTo("gerencia");
        assertThat(linha.path("ia").asString()).isEqualTo("claude-code");
        assertThat(linha.path("ferramenta").asString()).isEqualTo("reembolsar_pedido");
        assertThat(linha.path("motivo").asString()).isEqualTo("Passa de 200,00 € no pedido");
        assertThat(linha.path("versaoRegras").asString()).hasSize(12);
        assertThat(linha.path("quantidade").asInt()).isEqualTo(1);
        assertThat(linha.path("parametros").path("pedido").asString()).isEqualTo(String.valueOf(pedido));
        assertThat(linha.path("parametros").path("valor").asString()).isEqualTo("300.00");
        assertThat(linha.path("parametros").path("motivo").asString()).isEqualTo("Produto veio quebrado");
        assertThat(linha.path("quando").asString()).isNotBlank();
        assertThat(linha.path("chamada").asString()).isNotBlank();
    }

    @Test
    void vemDe50Em50DaMaisNovaParaAMaisAntigaEDaParaVoltar() throws Exception {
        String pessoa = pessoaNova("rui");
        linhas(pessoa, 120, "1 hour");
        JsonNode primeira = pagina("pessoa=" + pessoa);
        JsonNode segunda = pagina("pessoa=" + pessoa + "&antes=" + ids(primeira).getLast());
        JsonNode terceira = pagina("pessoa=" + pessoa + "&antes=" + ids(segunda).getLast());

        assertThat(List.of(ids(primeira).size(), ids(segunda).size(), ids(terceira).size())).containsExactly(50, 50, 20);
        List<Long> todas = new ArrayList<>(ids(primeira));
        todas.addAll(ids(segunda));
        todas.addAll(ids(terceira));
        // A primeira linha gravada é a mais nova.
        assertThat(todas).doesNotHaveDuplicates().isSorted();
        assertThat(primeira.path("maisNovas").asBoolean()).isFalse();
        assertThat(primeira.path("maisAntigas").asBoolean()).isTrue();
        assertThat(terceira.path("maisAntigas").asBoolean()).isFalse();

        JsonNode volta = pagina("pessoa=" + pessoa + "&depois=" + ids(terceira).getFirst());
        assertThat(ids(volta)).isEqualTo(ids(segunda));
        assertThat(volta.path("maisNovas").asBoolean()).isTrue();
        JsonNode inicio = pagina("pessoa=" + pessoa + "&depois=" + ids(segunda).getFirst());
        assertThat(ids(inicio)).isEqualTo(ids(primeira));
        assertThat(inicio.path("maisNovas").asBoolean()).isFalse();
    }

    @Test
    void abreNosUltimos7DiasEFiltraPorTudo() throws Exception {
        String pessoa = pessoaNova("rui");
        linhas(pessoa, 1, "6 days 23 hours");
        linhas(pessoa, 2, "7 days");
        assertThat(ids(pagina("pessoa=" + pessoa))).hasSize(1);
        assertThat(ids(pagina("pessoa=" + pessoa + "&dias=30"))).hasSize(3);
        assertThat(ids(pagina("pessoa=" + pessoa + "&dias=30&ia=codex&ferramenta=consultar_pedido&evento=negado"))).hasSize(3);
        for (String outro : List.of("ia=claude-code", "ferramenta=reembolsar_pedido", "evento=permitido")) {
            assertThat(ids(pagina("pessoa=" + pessoa + "&dias=30&" + outro))).as(outro).isEmpty();
        }
        assertThat(ids(pagina("pessoa=" + pessoa + "&dias=1"))).isEmpty();
    }

    /** Muitas linhas da IA, muitas da ferramenta, e quase nenhuma das duas: a busca não pode ler todas para achar esta. */
    @Test
    void filtrarPorIaEFerramentaNaoLeOAnoInteiro() {
        String nome = pessoaNova("rara");
        var dono = donoDasTabelas();
        String busca = "from historico h where h.quando >= now() - interval '365 days' and h.ia = '" + nome + "' and h.ferramenta = '" + nome
                + "' order by h.quando desc, h.id desc limit 51";
        var transacao = new TransactionTemplate(new DataSourceTransactionManager(dono));
        String plano = transacao.execute(situacao -> {
            situacao.setRollbackOnly();
            JdbcClient banco = JdbcClient.create(dono);
            banco.sql("insert into historico (quando, ia, ferramenta, evento, versao_regras) select now() - interval '30 days' - n * interval '1 second',"
                    + " case when n % 2 = 0 or n = 20001 then :nome else 'outra' end, case when n % 2 = 1 then :nome else 'outra' end, 'negado', 'v'"
                    + " from generate_series(1, 20001) n").param("nome", nome).update();
            banco.sql("analyze historico").update();
            assertThat(banco.sql("select count(*) from (select 1 " + busca + ") achadas").query(Integer.class).single()).isEqualTo(1);
            return String.join("\n", banco.sql("explain (analyze, costs off, timing off) select * " + busca).query(String.class).list());
        });
        assertThat(plano).contains("Index Scan").doesNotContain("Rows Removed by Filter");
    }

    @ParameterizedTest
    @ValueSource(strings = {"dias=0", "dias=99999", "dias=abc", "dias=", "antes=x", "antes=1&depois=2", "evento=pago", "pessoa=%00"})
    void perguntaErradaVira400(String pergunta) throws Exception {
        assertThat(painel("/api/historico?" + pergunta, "carla", "auditoria").getStatus()).isEqualTo("dias=".equals(pergunta) ? 200 : 400);
    }

    @Test
    void oCaminhoJuntaAsEtapasDaMesmaChamada() throws Exception {
        String bruno = pessoaNova("bruno");
        reembolsa(gerente(bruno), pedidoNovo("480.00"), "50.00");
        reembolsa(gerente(bruno), pedidoNovo("480.00"), "60.00");
        long id = historicoDe(bruno).get(0).path("id").asLong();
        JsonNode caminho = json.readTree(painel("/api/historico/" + id, "carla", "auditoria").getContentAsString());

        assertThat(caminho).extracting(l -> l.path("evento").asString()).containsExactly("permitido", "concluido");
        assertThat(caminho).extracting(l -> l.at("/parametros/valor").asString()).containsOnly("60.00");
        assertThat(painel("/api/historico/999999999", "carla", "auditoria").getStatus()).isEqualTo(404);
        assertThat(painel("/api/historico/abc", "carla", "auditoria").getStatus()).isEqualTo(400);
    }

    @Test
    void sugerePessoasPeloComecoDoNome() throws Exception {
        String unica = pessoaNova("zuleica");
        chama(cracha(unica, "codex", "suporte"), "consultar_pedido", Map.of("pedido", 120));
        String achadas = painel("/api/historico/pessoas?comeca=" + unica.substring(0, 12).toUpperCase(), "carla", "auditoria").getContentAsString();
        assertThat(achadas).contains("\"pessoa\":\"" + unica + "\"", "\"equipe\":\"suporte\"");
        assertThat(painel("/api/historico/pessoas?comeca=%25", "carla", "auditoria").getContentAsString()).isEqualTo("[]");
        assertThat(painel("/api/historico/pessoas", "carla", "auditoria").getContentAsString()).isEqualTo("[]");
    }

    @Test
    void soAAuditoriaLe() throws Exception {
        for (String equipe : List.of("suporte", "gerencia", "direcao", "seguranca")) {
            for (String rota : List.of("/api/historico", "/api/historico/1", "/api/historico/pessoas?comeca=a")) {
                assertThat(painel(rota, "x", equipe).getStatus()).as(equipe + rota).isEqualTo(403);
            }
        }
        assertThat(painel("/api/historico", "x").getStatus()).isEqualTo(403);
        assertThat(painel("/api/historico", "x", "auditoria", "suporte").getStatus()).isEqualTo(403);
    }

    /** Regra 5 de nunca.txt. */
    @Test
    void historicoNaoMudaNemSome() {
        linhas("intocavel", 1, "1 hour");
        for (String comando : List.of("update historico set motivo = 'outro'", "delete from historico", "truncate historico",
                "alter table historico disable trigger user", "drop table historico")) {
            assertThatThrownBy(() -> daCentral.sql(comando).update()).as(comando).hasMessageContaining("historico");
        }
        // Nem o dono das tabelas consegue por engano.
        for (String comando : List.of("update historico set motivo = 'outro'", "delete from historico", "truncate historico")) {
            assertThatThrownBy(() -> banco().sql(comando).update()).as(comando).hasMessageContaining("não pode ser alterado nem apagado");
        }
        assertThat(banco().sql("select count(*) from historico where pessoa = 'intocavel'").query(Integer.class).single()).isPositive();
    }

    /** Regra 2 de nunca.txt. */
    @Test
    void semHistoricoNaoHaAcao() throws Exception {
        String bruno = pessoaNova("bruno");
        long pedido = pedidoNovo("2400.00");
        // Nenhuma linha entra: a decisão não pode ser gravada, e a sala nem fica sabendo.
        int consultas = SALAS.consultas();
        naoEntram(bruno, "true", () -> {
            assertThat(resultado(chama(gerente(bruno), "consultar_pedido", Map.of("pedido", pedido)))).isEqualTo("falhou");
            assertThat(SALAS.consultas()).isEqualTo(consultas);
            assertThat(resultado(reembolsa(gerente(bruno), pedido, "50.00"))).isEqualTo("falhou");
        });
        assertThat(pagamentosDe(bruno)).isEmpty();
        assertThat(eventosDe(bruno)).isEmpty();

        // Só a decisão entra, e o resultado não: ela já está no histórico quando a sala paga, e o resultado chega depois.
        Map<String, Object> campos = reembolso(pedido, 50, "sem-resultado");
        naoEntram(bruno, "evento = 'concluido'", () -> assertThat(resultado(chama(gerente(bruno), "reembolsar_pedido", campos))).isEqualTo("falhou"));
        assertThat(eventosDe(bruno)).containsExactly("falhou", "permitido");
        assertThat(reembolsosPagos(bruno)).isEqualTo(1);
        passamCincoSegundos(bruno);
        assertThat(resultado(chama(gerente(bruno), "reembolsar_pedido", campos))).isEqualTo("concluído");
        assertThat(eventosDe(bruno)).filteredOn("concluido"::equals).hasSize(1);
        assertThat(reembolsosPagos(bruno)).isEqualTo(1);
    }

    private interface Acao {
        void faz() throws Exception;
    }

    private void naoEntram(String pessoa, String quais, Acao acao) throws Exception {
        banco().sql("alter table historico add constraint defeito check (pessoa <> '" + pessoa + "' or not (" + quais + ")) not valid").update();
        try {
            acao.faz();
        } finally {
            banco().sql("alter table historico drop constraint defeito").update();
        }
    }

    @Test
    void crachaEscritoNoMotivoNaoFicaGuardado() throws Exception {
        String bruno = pessoaNova("bruno");
        Map<String, Object> campos = reembolso(pedidoNovo("480.00"), 300, "segredo");
        campos.put("motivo", "use eyJhbGciOiJSUzI1NiJ9.eyJzdWIiOiIxIn0.c2VncmVkbw ou Bearer abc.def\u0000\u202e agora");
        chama(gerente(bruno), "reembolsar_pedido", campos);

        String guardado = historicoDe(bruno).get(0).at("/parametros/motivo").asString();
        assertThat(guardado).isEqualTo("use [crachá apagado] ou [crachá apagado] agora");
        assertThat(banco().sql("select motivo from solicitacoes where pessoa = :p").param("p", bruno).query(String.class).single()).isEqualTo(guardado);
    }

    @Test
    void recusasRepetidasNoMinutoViramUmaLinhaSo() throws Exception {
        String origem = pessoaNova("origem");
        for (int i = 0; i < 30; i++) {
            mvc.perform(porMcp().with(p -> {
                p.setRemoteAddr(origem);
                return p;
            }));
        }
        assertThat(quantidadesDe(origem)).startsWith(1).hasSizeBetween(1, 2);

        banco().sql("update recusas_no_minuto set minuto = minuto - interval '2 minutes' where origem = :o").param("o", origem).update();
        recusas.fechaMinutos();
        recusas.fechaMinutos();

        // Na virada do minuto são duas contagens em vez de uma. A soma é sempre a mesma.
        assertThat(quantidadesDe(origem).stream().mapToInt(Integer::intValue).sum()).isEqualTo(30);
        assertThat(quantidadesDe(origem)).hasSizeBetween(2, 4);
    }

    @Test
    void recusasDePessoasDiferentesNoMesmoEnderecoNaoSeMisturam() throws Exception {
        String endereco = pessoaNova("origem");
        String ana = pessoaNova("ana");
        String bruno = pessoaNova("bruno");
        usaNoLugarErrado(ana, endereco, 1);
        usaNoLugarErrado(bruno, endereco, 3);

        banco().sql("update recusas_no_minuto set minuto = minuto - interval '2 minutes' where origem like :o").param("o", endereco + "%").update();
        recusas.fechaMinutos();

        assertThat(vezesDe(ana)).isEqualTo(1);
        assertThat(vezesDe(bruno)).isEqualTo(3);
    }

    private void usaNoLugarErrado(String pessoa, String endereco, int vezes) throws Exception {
        for (int i = 0; i < vezes; i++) {
            var resposta = mvc.perform(get("/api/eu").with(cracha(pessoa, "claude-code", "suporte")).with(p -> {
                p.setRemoteAddr(endereco);
                return p;
            })).andReturn().getResponse();
            assertThat(resposta.getStatus()).isEqualTo(403);
        }
    }

    private int vezesDe(String pessoa) throws Exception {
        int vezes = 0;
        for (JsonNode linha : historicoDe(pessoa)) {
            vezes += linha.path("quantidade").asInt();
        }
        return vezes;
    }

    private List<Integer> quantidadesDe(String origem) {
        return banco().sql("select quantidade from historico where motivo like :o order by id").param("o", "%" + origem + "%").query(Integer.class).list();
    }

    @Test
    void acoesJuntasNaoPerdemLinha() throws Exception {
        String ana = pessoaNova("ana");
        juntas(java.util.Collections.nCopies(20, () -> chama(cracha(ana, "codex", "suporte"), "consultar_pedido", Map.of("pedido", 120))));
        assertThat(eventosDe(ana)).hasSize(40);
        assertThat(historicoDe(ana)).extracting(l -> UUID.fromString(l.path("chamada").asString())).doesNotContainNull();
    }
}
