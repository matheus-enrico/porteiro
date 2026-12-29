package com.exemplo.app.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.exemplo.app.LoginNoKeycloak;
import com.exemplo.app.PorteiroTeste;
import com.exemplo.app.service.SolicitacaoService;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.JsonNode;

class SolicitacaoTests extends PorteiroTeste {

    @Autowired
    private SolicitacaoService solicitacoes;
    @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}")
    private String emissor;

    private JsonNode lista(int pagina) throws Exception {
        MockHttpServletResponse resposta = painel("/api/solicitacoes?pagina=" + pagina, "elisa", "direcao");
        assertThat(resposta.getStatus()).as(resposta.getContentAsString()).isEqualTo(200);
        return json.readTree(resposta.getContentAsString());
    }

    /** Procura em todas as páginas: outros testes também deixam solicitações abertas. */
    private JsonNode naLista(String id) throws Exception {
        for (int pagina = 1;; pagina++) {
            JsonNode lida = lista(pagina);
            for (JsonNode s : lida.path("solicitacoes")) {
                if (id.equals(s.path("id").asString())) {
                    return s;
                }
            }
            if (!lida.path("mais").asBoolean()) {
                return null;
            }
        }
    }

    private JsonNode corpo(MockHttpServletResponse resposta, int codigo) throws Exception {
        assertThat(resposta.getStatus()).as(resposta.getContentAsString()).isEqualTo(codigo);
        return json.readTree(resposta.getContentAsString());
    }

    @Test
    void aSolicitacaoApareceParaADirecaoComTudoParaDecidir() throws Exception {
        String bruno = pessoaNova("bruno");
        long pedido = pedidoNovo("480.00");
        JsonNode s = naLista(solicitacaoNova(bruno, pedido, "300.00"));

        assertThat(s.path("pedido").asLong()).isEqualTo(pedido);
        assertThat(s.path("valorDoPedido").asString()).isEqualTo("480.00");
        assertThat(s.path("valor").asString()).isEqualTo("300.00");
        assertThat(s.path("textoDaIa").asString()).isEqualTo("Produto veio quebrado");
        assertThat(s.path("porque").asString()).isEqualTo("Passa de 200,00 € no pedido");
        assertThat(s.path("pessoa").asString()).isEqualTo(bruno);
        assertThat(s.path("nome").asString()).isEqualTo(bruno + " Teste");
        assertThat(s.path("ia").asString()).isEqualTo("claude-code");
        assertThat(s.path("situacao").asString()).isEqualTo("aguardando");
        assertThat(java.time.Duration.between(java.time.Instant.parse(s.path("criadaEm").asString()), java.time.Instant.parse(s.path("venceEm").asString())))
                .isEqualTo(java.time.Duration.ofMinutes(30));
        JsonNode pagina = lista(1);
        assertThat(pagina.path("agora").asString()).isNotBlank();
        assertThat(pagina.path("fuso").asString()).isEqualTo("Europe/Lisbon");
    }

    @Test
    void aprovarPagaUmaVezEAIaVeConcluida() throws Exception {
        String bruno = pessoaNova("bruno");
        long pedido = pedidoNovo("480.00");
        Map<String, Object> campos = reembolso(pedido, new BigDecimal("300.00"), "a-mesma");
        String id = chama(gerente(bruno), "reembolsar_pedido", campos).path("solicitacao").asString();
        assertThat(situacaoVistaPor(gerente(bruno), id)).isEqualTo("aguardando");

        JsonNode feita = corpo(aprova(id), 200);

        assertThat(feita.path("situacao").asString()).isEqualTo("concluida");
        assertThat(feita.path("mensagem").asString()).isEqualTo("Reembolso de 300,00 € do pedido " + pedido + " feito.");
        assertThat(totalPago(bruno)).isEqualByComparingTo("300.00");
        assertThat(situacaoVistaPor(gerente(bruno), id)).isEqualTo("concluída");
        assertThat(resultado(chama(gerente(bruno), "reembolsar_pedido", campos))).isEqualTo("concluído");
        assertThat(reembolsosPagos(bruno)).isEqualTo(1);

        JsonNode fechada = naLista(id);
        assertThat(fechada.path("situacao").asString()).isEqualTo("concluida");
        assertThat(fechada.path("resolvidaPor").asString()).isEqualTo("elisa");
        assertThat(fechada.path("nomeDeQuemResolveu").asString()).isEqualTo("elisa Teste");
        assertThat(fechada.path("encerradaEm").asString()).isNotBlank();
    }

    @Test
    void oHistoricoContaQuemPediuEQuemAprovou() throws Exception {
        String bruno = pessoaNova("bruno");
        String id = solicitacaoNova(bruno, pedidoNovo("480.00"), "300.00");
        long linha = historicoDe(bruno).get(0).path("id").asLong();
        aprova(id);
        situacaoVistaPor(gerente(bruno), id);

        JsonNode caminho = json.readTree(painel("/api/historico/" + linha, "carla", "auditoria").getContentAsString());

        assertThat(caminho).extracting(l -> l.path("evento").asString()).containsExactly("aguardando", "aprovado", "concluido");
        assertThat(caminho).extracting(l -> l.path("pessoa").asString()).containsExactly(bruno, "elisa", bruno);
        assertThat(caminho).extracting(l -> l.path("ia").asString()).containsExactly("claude-code", "painel", "claude-code");
        assertThat(caminho).extracting(l -> l.path("solicitacao").asString()).containsOnly(id);
        assertThat(caminho).extracting(l -> l.at("/parametros/valor").asString()).containsOnly("300.00");
        assertThat(caminho.get(1).path("nome").asString()).isEqualTo("elisa Teste");
    }

    @Test
    void negarEncerraSemPagarEOMotivoEOpcional() throws Exception {
        String bruno = pessoaNova("bruno");
        long pedido = pedidoNovo("2400.00");
        for (String motivo : new String[] {null, "{}", "{\"motivo\":\"\"}", "{\"motivo\":\"O pedido já foi trocado\\u0000\"}"}) {
            String id = solicitacaoNova(bruno, pedido, "900.00");
            assertThat(corpo(nega(id, motivo), 200).path("situacao").asString()).isEqualTo("negada");
            assertThat(situacaoVistaPor(gerente(bruno), id)).isEqualTo("negada");
            assertThat(corpo(aprova(id), 409).path("detail").asString()).isEqualTo("Esta solicitação já foi negada. Nada foi pago.");
        }
        assertThat(reembolsosPagos(bruno)).isZero();
        JsonNode daElisa = json.readTree(painel("/api/historico?pessoa=elisa&evento=negado", "carla", "auditoria").getContentAsString()).path("linhas");
        assertThat(daElisa.get(0).path("motivo").asString()).isEqualTo("Negado no painel: O pedido já foi trocado");
        assertThat(daElisa.get(1).path("motivo").asString()).isEqualTo("Negado no painel");
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"motivo\":7}", "{\"motivo\":", "[]", "7"})
    void corpoErradoAoNegarVira400ENadaMuda(String errado) throws Exception {
        String bruno = pessoaNova("bruno");
        String id = solicitacaoNova(bruno, pedidoNovo("480.00"), "300.00");
        assertThat(nega(id, errado).getStatus()).isEqualTo("{\"motivo\":7}".equals(errado) ? 200 : 400);
        assertThat(nega(solicitacaoNova(bruno, pedidoNovo("480.00"), "300.00"), "{\"motivo\":\"" + "x".repeat(301) + "\"}").getStatus()).isEqualTo(400);
    }

    @Test
    void vencidaNaoPodeSerAprovadaMesmoQueNinguemATenhaMarcado() throws Exception {
        String bruno = pessoaNova("bruno");
        long pedido = pedidoNovo("2400.00");
        String id = solicitacaoNova(bruno, pedido, "900.00");
        vence(id);

        assertThat(naLista(id).path("situacao").asString()).isEqualTo("vencida");
        assertThat(situacaoVistaPor(gerente(bruno), id)).isEqualTo("vencida");
        assertThat(corpo(aprova(id), 409).path("detail").asString()).isEqualTo("Esta solicitação venceu. Nada foi pago.");
        assertThat(nega(id, null).getStatus()).isEqualTo(409);
        assertThat(resultado(reembolsa(gerente(bruno), pedido, "150.00"))).isEqualTo("concluído");
        assertThat(totalPago(bruno)).isEqualByComparingTo("150.00");
    }

    @Test
    void oEventoVencidoEntraUmaVezSo() throws Exception {
        String bruno = gerenteConhecido();
        String id = solicitacaoNova(bruno, pedidoNovo("480.00"), "300.00");
        vence(id);

        List<Callable<Object>> rotinas = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            rotinas.add(() -> {
                solicitacoes.marcaVencidas();
                return null;
            });
        }
        juntas(rotinas);
        solicitacoes.marcaVencidas();

        assertThat(eventosDe(bruno)).filteredOn("vencido"::equals).hasSize(1);
        JsonNode linha = historicoDe(bruno).get(0);
        assertThat(linha.path("evento").asString()).isEqualTo("vencido");
        assertThat(linha.path("motivo").asString()).isEqualTo("Passaram 30 minutos sem resposta");
        assertThat(linha.path("solicitacao").asString()).isEqualTo(id);
        assertThat(situacaoVistaPor(gerente(bruno), id)).isEqualTo("vencida");
        assertThat(naLista(id).path("situacao").asString()).isEqualTo("vencida");
    }

    @Test
    void repetirAChamadaDevolveAMesmaSolicitacaoEmQualquerSituacao() throws Exception {
        String bruno = pessoaNova("bruno");
        Map<String, Object> campos = reembolso(pedidoNovo("480.00"), 300, "x1");
        String id = chama(gerente(bruno), "reembolsar_pedido", campos).path("solicitacao").asString();
        nega(id, null);

        JsonNode repetida = chama(gerente(bruno), "reembolsar_pedido", campos);

        assertThat(repetida.path("solicitacao").asString()).isEqualTo(id);
        assertThat(resultado(repetida)).isEqualTo("negada");
        // "Aguardando" depois de negada enganaria quem audita.
        assertThat(eventosDe(bruno)).containsExactly("negado", "aguardando");
    }

    @Test
    void ninguemAprovaNemNegaAPropriaSolicitacao() throws Exception {
        // Quem pediu mudou de equipe, e a nova é a que aprova.
        String elisa = pessoaNova("elisa");
        String id = solicitacaoNova(elisa, pedidoNovo("480.00"), "300.00");
        for (String acao : List.of("aprovar", "negar")) {
            JsonNode recusa = corpo(envia("/api/solicitacoes/" + id + "/" + acao, null, elisa, "direcao"), 403);
            assertThat(recusa.path("detail").asString()).isEqualTo("Ninguém resolve a própria solicitação.");
            assertThat(recusa.path("bloqueada").asBoolean()).isFalse();
        }
        assertThat(reembolsosPagos(elisa)).isZero();
        assertThat(naLista(id).path("situacao").asString()).isEqualTo("aguardando");
        assertThat(eventosDe(elisa)).containsExactly("negado", "negado", "aguardando");
    }

    @Test
    void soQuemCriouEnxerga() throws Exception {
        String bruno = pessoaNova("bruno");
        String id = solicitacaoNova(bruno, pedidoNovo("480.00"), "300.00");

        assertThat(situacaoVistaPor(gerente(pessoaNova("marta")), id)).isEqualTo("solicitação não encontrada");
        assertThat(situacaoVistaPor(gerente(bruno), UUID.randomUUID().toString())).isEqualTo("solicitação não encontrada");
        assertThat(situacaoVistaPor(gerente(bruno), "1")).contains("o número da solicitação");
        assertThat(situacaoVistaPor(cracha(bruno, "claude-code", "suporte"), id)).isEqualTo("a equipe suporte não pode ver solicitações");
    }

    @Test
    void soADirecaoVeEResolve() throws Exception {
        String bruno = pessoaNova("bruno");
        String id = solicitacaoNova(bruno, pedidoNovo("480.00"), "300.00");
        for (String equipe : List.of("suporte", "gerencia", "auditoria", "seguranca")) {
            assertThat(painel("/api/solicitacoes", "x", equipe).getStatus()).as(equipe).isEqualTo(403);
            for (String acao : List.of("aprovar", "negar")) {
                assertThat(envia("/api/solicitacoes/" + id + "/" + acao, null, "x", equipe).getStatus()).as(equipe).isEqualTo(403);
            }
        }
        assertThat(envia("/api/solicitacoes/" + id + "/aprovar", null, "x", "direcao", "suporte").getStatus()).isEqualTo(403);
        assertThat(reembolsosPagos(bruno)).isZero();
        assertThat(aprova(UUID.randomUUID().toString()).getStatus()).isEqualTo(404);
        assertThat(aprova("1").getStatus()).isEqualTo(400);
        assertThat(painel("/api/solicitacoes?pagina=0", "elisa", "direcao").getStatus()).isEqualTo(400);
        assertThat(painel("/api/solicitacoes?pagina=2147483647", "elisa", "direcao").getStatus()).isEqualTo(400);
    }

    /** Regra 3 de nunca.txt: com o crachá de verdade da Elisa, tirado por uma IA. */
    @Test
    void iaNuncaAprovaSolicitacao() throws Exception {
        String bruno = pessoaNova("bruno");
        String id = solicitacaoNova(bruno, pedidoNovo("480.00"), "300.00");
        for (String ia : List.of("claude-code", "codex")) {
            String cracha = LoginNoKeycloak.cracha(emissor, "elisa", ia);
            for (String acao : List.of("aprovar", "negar")) {
                assertThat(mvc.perform(post("/api/solicitacoes/" + id + "/" + acao).header("Authorization", "Bearer " + cracha))
                        .andReturn().getResponse().getStatus()).as(ia + acao).isEqualTo(403);
            }
        }
        assertThat(resultado(chama(cracha("elisa", "claude-code", "direcao"), "aprovar_solicitacao", Map.of("solicitacao", id)))).isEqualTo("negado");
        assertThat(reembolsosPagos(bruno)).isZero();
        assertThat(situacaoVistaPor(gerente(bruno), id)).isEqualTo("aguardando");
        assertThat(aprova(id).getStatus()).isEqualTo(200);
    }

    @Test
    void duasAbasJuntasPagamUmaVezSo() throws Exception {
        String bruno = gerenteConhecido();
        String id = solicitacaoNova(bruno, pedidoNovo("480.00"), "300.00");
        List<Callable<MockHttpServletResponse>> abas = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            abas.add(() -> aprova(id));
            abas.add(() -> nega(id, null));
        }
        List<MockHttpServletResponse> respostas = juntas(abas);

        assertThat(respostas).filteredOn(r -> r.getStatus() == 200).hasSize(1);
        assertThat(respostas).filteredOn(r -> r.getStatus() == 409).hasSize(19);
        String situacao = situacaoVistaPor(gerente(bruno), id);
        assertThat(reembolsosPagos(bruno)).isEqualTo("concluída".equals(situacao) ? 1 : 0);
        assertThat(corpo(aprova(id), 409).path("detail").asString()).startsWith("Esta solicitação já foi ");
    }

    @Test
    void naAprovacaoASomaDoPedidoEConferidaDeNovo() throws Exception {
        String bruno = pessoaNova("bruno");
        // No primeiro, a soma passaria do limite de 1.000; no segundo, do valor do pedido. No terceiro, cabe justo.
        String[][] casos = {{"2400.00", "700.01", "passa de 1.000,00 € no pedido"}, {"480.00", "180.01", "passa do valor do pedido"}, {"480.00", "180.00", null}};
        for (String[] caso : casos) {
            long pedido = pedidoNovo(caso[0]);
            String id = solicitacaoNova(bruno, pedido, "300.00");
            banco().sql("insert into reembolsos (id, pedido, valor, pessoa, id_chamada, criado_em) values (gen_random_uuid(), :p, :v, 'outra', gen_random_uuid()::text, now())")
                    .param("p", pedido).param("v", new BigDecimal(caso[1])).update();
            MockHttpServletResponse resposta = aprova(id);
            assertThat(resposta.getStatus()).as(caso[1]).isEqualTo(caso[2] == null ? 200 : 409);
            if (caso[2] != null) {
                assertThat(resposta.getContentAsString()).contains(caso[2]);
                assertThat(situacaoVistaPor(gerente(bruno), id)).isEqualTo("negada");
                assertThat(naLista(id).path("resolvidaPor").isNull()).isTrue();
            }
        }
        assertThat(totalPago(bruno)).isEqualByComparingTo("300.00");
    }

    @Test
    void quemPediuFoiBloqueadoNadaEPago() throws Exception {
        String bruno = pessoaNova("bruno");
        String id = solicitacaoNova(bruno, pedidoNovo("480.00"), "300.00");
        bloqueia("pessoa", bruno);

        assertThat(corpo(aprova(id), 409).path("detail").asString()).contains(bruno + " está com bloqueio da segurança");
        assertThat(reembolsosPagos(bruno)).isZero();
    }

    @Test
    void quemAprovaFoiBloqueadoNadaAcontece() throws Exception {
        String bruno = pessoaNova("bruno");
        String elisa = pessoaNova("elisa");
        String id = solicitacaoNova(bruno, pedidoNovo("480.00"), "300.00");
        bloqueia("pessoa", elisa);

        assertThat(corpo(envia("/api/solicitacoes/" + id + "/aprovar", null, elisa, "direcao"), 403).path("bloqueada").asBoolean()).isTrue();
        assertThat(painel("/api/solicitacoes", elisa, "direcao").getStatus()).isEqualTo(403);
        assertThat(reembolsosPagos(bruno)).isZero();
    }

    /** Regra 2 de nunca.txt, também na aprovação. */
    @Test
    void semHistoricoAAprovacaoNaoPaga() throws Exception {
        String bruno = pessoaNova("bruno");
        String id = solicitacaoNova(bruno, pedidoNovo("480.00"), "300.00");
        for (String evento : List.of("aprovado", "concluido")) {
            banco().sql("alter table historico add constraint defeito check (solicitacao_id <> '" + id + "' or evento <> '" + evento + "') not valid").update();
            try {
                assertThat(aprova(id).getStatus()).isEqualTo(503);
            } finally {
                banco().sql("alter table historico drop constraint defeito").update();
            }
            assertThat(reembolsosPagos(bruno)).isZero();
            assertThat(situacaoVistaPor(gerente(bruno), id)).isEqualTo("aguardando");
        }
        assertThat(aprova(id).getStatus()).isEqualTo(200);
    }

    @Test
    void oAprovadoPorOutraPessoaNaoContaNoDia() throws Exception {
        String bruno = pessoaNova("bruno");
        aprova(solicitacaoNova(bruno, pedidoNovo("2400.00"), "990.00"));
        assertThat(resultado(reembolsa(gerente(bruno), pedidoNovo("480.00"), "200.00"))).isEqualTo("concluído");
    }

    @Test
    void aListaVemEmPaginasComAsAbertasPrimeiroEAsDeOntemSomem() throws Exception {
        String rui = pessoaNova("rui");
        String antiga = solicitacaoNova(rui, pedidoNovo("480.00"), "300.00");
        banco().sql("update solicitacoes set criada_em = now() - interval '25 hours', vence_em = now() - interval '24 hours 30 minutes' where id = :id::uuid")
                .param("id", antiga).update();
        banco().sql("insert into solicitacoes (id, id_chamada, pedido, valor, motivo, pessoa, equipe, ia, situacao, criada_em, vence_em) select gen_random_uuid(), "
                + "'p' || n, 120, 1, 'x', :r, 'gerencia', 'claude-code', 'negada', now(), now() + n * interval '1 minute' from generate_series(1, 60) n")
                .param("r", rui).update();
        String aberta = solicitacaoNova(rui, pedidoNovo("480.00"), "300.00");

        List<String> situacoes = new ArrayList<>();
        List<String> vistas = new ArrayList<>();
        JsonNode pagina;
        int numero = 0;
        do {
            pagina = lista(++numero);
            assertThat(pagina.path("solicitacoes").size()).isLessThanOrEqualTo(50);
            pagina.path("solicitacoes").forEach(s -> {
                situacoes.add(s.path("situacao").asString());
                vistas.add(s.path("id").asString());
            });
        } while (pagina.path("mais").asBoolean());

        assertThat(numero).isGreaterThan(1);
        assertThat(vistas).contains(aberta).doesNotContain(antiga).doesNotHaveDuplicates();
        int abertas = situacoes.lastIndexOf("aguardando") + 1;
        assertThat(situacoes.subList(0, abertas)).containsOnly("aguardando");
        assertThat(pagina.path("aguardando").asInt()).isEqualTo(abertas);
        assertThat(new BigDecimal(pagina.path("total").asString())).isGreaterThanOrEqualTo(new BigDecimal("300.00"));
    }

    /** Sorteia pedidos, aprovações, recusas e vencimentos, e confere depois de cada passo o que tem de valer sempre. */
    @Test
    void emQualquerSequenciaNadaPassaDoLimiteNemEPagoDuasVezes() throws Exception {
        long semente = System.nanoTime();
        Random sorteio = new Random(semente);
        for (int rodada = 0; rodada < 6; rodada++) {
            String[] pessoas = {pessoaNova("a"), pessoaNova("b")};
            long[] pedidos = {pedidoNovo("2400.00"), pedidoNovo("450.00")};
            List<String> ids = new ArrayList<>();
            for (int passo = 0; passo < 25; passo++) {
                if (ids.isEmpty() || sorteio.nextInt(5) < 2) {
                    BigDecimal valor = BigDecimal.valueOf(1 + sorteio.nextInt(50_000), 2);
                    JsonNode r = chama(gerente(pessoas[sorteio.nextInt(2)]), "reembolsar_pedido", reembolso(pedidos[sorteio.nextInt(2)], valor, "id" + sorteio.nextInt(20)));
                    if (r.has("solicitacao")) {
                        ids.add(r.path("solicitacao").asString());
                    }
                } else {
                    mexe(ids.get(sorteio.nextInt(ids.size())), sorteio.nextInt(4));
                }
                confere(pedidos, "semente " + semente + ", rodada " + rodada + ", passo " + passo);
            }
        }
    }

    private void mexe(String id, int acao) throws Exception {
        switch (acao) {
            case 0 -> nega(id, null);
            case 1 -> vence(id);
            default -> aprova(id);
        }
    }

    private void confere(long[] pedidos, String onde) {
        for (long pedido : pedidos) {
            assertThat(conta("select coalesce(sum(r.valor), 0) <= least(p.valor, 1000) from pedidos p left join reembolsos r on r.pedido = p.numero "
                    + "where p.numero = :p group by p.valor", pedido)).as(onde).isTrue();
            // Concluída e paga andam sempre juntas, uma para uma.
            assertThat(conta("select count(*) = 0 from solicitacoes s full join reembolsos r on r.solicitacao_id = s.id "
                    + "where coalesce(s.pedido, r.pedido) = :p and (s.id is not null or r.solicitacao_id is not null) "
                    + "and (s.situacao = 'concluida') is distinct from (r.id is not null)", pedido)).as(onde).isTrue();
        }
    }

    private boolean conta(String sql, long pedido) {
        return banco().sql(sql).param("p", pedido).query(Boolean.class).single();
    }
}
