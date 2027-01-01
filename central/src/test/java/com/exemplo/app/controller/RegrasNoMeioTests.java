package com.exemplo.app.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.exemplo.app.RegrasTeste;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/** Os caminhos que cruzam funções: o que acontece com o que já estava aberto quando as regras mudam. */
class RegrasNoMeioTests extends RegrasTeste {

    private static ArrayNode tela(ObjectNode regras, String qual) {
        return ((ObjectNode) regras.path("telas")).putArray(qual);
    }

    /** Lê todas as páginas: outros testes deste banco também deixam solicitações abertas. */
    private boolean naFilaDe(String solicitacao, String pessoa, String equipe) throws Exception {
        boolean achou = false;
        int abertas = 0;
        for (int pagina = 1;; pagina++) {
            MockHttpServletResponse resposta = painel("/api/solicitacoes?pagina=" + pagina, pessoa, equipe);
            assertThat(resposta.getStatus()).as(resposta.getContentAsString()).isEqualTo(200);
            JsonNode fila = le(resposta);
            for (JsonNode s : fila.path("solicitacoes")) {
                abertas += "aguardando".equals(s.path("situacao").asString()) ? 1 : 0;
                achou |= solicitacao.equals(s.path("id").asString());
            }
            if (!fila.path("mais").asBoolean()) {
                assertThat(fila.path("aguardando").asInt()).isEqualTo(abertas);
                return achou;
            }
        }
    }

    @Test
    void aSolicitacaoPassaParaAEquipeQueAprovaAgora() throws Exception {
        String id = solicitacaoNova(bruno, pedidoNovo("480.00"), "300.00");
        muda(r -> {
            tela(r, "aprovacoes").add("direcao").add("seguranca");
            reembolso(r).put("aprovadores", "seguranca");
        });
        assertThat(naFilaDe(id, "elisa", "direcao")).isFalse();
        assertThat(naFilaDe(id, "diego", "seguranca")).isTrue();
        for (MockHttpServletResponse r : new MockHttpServletResponse[] {aprova(id), nega(id, null)}) {
            assertThat(r.getStatus()).isEqualTo(403);
            assertThat(le(r).path("motivo").asString()).isEqualTo("sem_permissao");
        }
        assertThat(situacaoVistaPor(gerente(bruno), id)).isEqualTo("aguardando");
        assertThat(envia("/api/solicitacoes/" + id + "/aprovar", null, "diego", "seguranca").getStatus()).isEqualTo(200);
        assertThat(reembolsosPagos(bruno)).isEqualTo(1);
    }

    @Test
    void semATelaDeAprovacoesTambemESemPermissao() throws Exception {
        String id = solicitacaoNova(bruno, pedidoNovo("480.00"), "300.00");
        muda(r -> {
            tela(r, "aprovacoes").add("seguranca");
            reembolso(r).put("aprovadores", "seguranca");
        });
        assertThat(aprova(id).getStatus()).isEqualTo(403);
        assertThat(painel("/api/solicitacoes", "elisa", "direcao").getStatus()).isEqualTo(403);
        assertThat(le(painel("/api/eu", "diego", "seguranca")).path("telas")).extracting(JsonNode::asString).containsExactly("aprovacoes", "bloqueios", "regras");
        assertThat(situacaoVistaPor(gerente(bruno), id)).isEqualTo("aguardando");
    }

    @Test
    void seAEquipeNaoReembolsaMaisAprovarNegaComOMotivo() throws Exception {
        String id = solicitacaoNova(bruno, pedidoNovo("480.00"), "300.00");
        muda(r -> ((ObjectNode) r.at("/equipes/gerencia")).remove("reembolsar_pedido"));
        assertThat(naFilaDe(id, "elisa", "direcao")).as("não fica esquecida").isTrue();
        MockHttpServletResponse resposta = aprova(id);
        assertThat(resposta.getStatus()).isEqualTo(409);
        assertThat(resposta.getContentAsString()).contains("a equipe gerencia não pode reembolsar", "\"situacao\":\"negada\"");
        assertThat(reembolsosPagos(bruno)).isZero();
    }

    @Test
    void aSolicitacaoAbertaMantemOPrazoENaAprovacaoValeOLimiteNovo() throws Exception {
        String id = solicitacaoNova(bruno, pedidoNovo("480.00"), "300.00");
        String prazo = "select vence_em::text from solicitacoes where id = :id";
        String antes = banco().sql(prazo).param("id", UUID.fromString(id)).query(String.class).single();
        muda(r -> {
            r.put("prazo_da_solicitacao_minutos", 5);
            reembolso(r).put("valor_com_aprovacao", "250.00");
        });
        assertThat(banco().sql(prazo).param("id", UUID.fromString(id)).query(String.class).single()).isEqualTo(antes);
        assertThat(aprova(id).getContentAsString()).contains("passa de 250,00 € no pedido");
        assertThat(banco().sql("select evento, versao_regras from historico where solicitacao_id = :id order by id").param("id", UUID.fromString(id))
                .query((r, n) -> r.getString(1) + " " + r.getString(2)).list())
                .containsExactly("aguardando " + regrasDaPrimeiraVersao(), "negado " + regras().at("/versao/resumo").asString());
    }

    private String regrasDaPrimeiraVersao() {
        return banco().sql("select resumo from versoes_das_regras order by numero limit 1").query(String.class).single();
    }

    @Test
    void semOHistoricoAAuditoriaPerdeATelaNoProximoClique() throws Exception {
        assertThat(painel("/api/historico", "carla", "auditoria").getStatus()).isEqualTo(200);
        muda(r -> tela(r, "historico").add("seguranca"));
        assertThat(painel("/api/historico", "carla", "auditoria").getStatus()).isEqualTo(403);
        assertThat(painel("/api/historico", "diego", "seguranca").getStatus()).isEqualTo(200);
        assertThat(le(painel("/api/eu", "carla", "auditoria")).path("telas")).extracting(JsonNode::asString).containsExactly("gastos");
    }

    private MockHttpServletResponse reserva(String pessoa, String equipe, int tokens) throws Exception {
        MockHttpServletResponse resposta = mvc.perform(post("/interno/gastos").header("X-Prova", ENTRADA.prova()).with(cracha(pessoa, "assistente", equipe))
                .contentType("application/json").content("{\"id\":\"" + UUID.randomUUID() + "\",\"modelo\":\"demonstracao\",\"tokens\":" + tokens + "}")).andReturn().getResponse();
        resposta.setCharacterEncoding("UTF-8");
        return resposta;
    }

    private int gastoDe(String pessoa) {
        return banco().sql("select coalesce(sum(tokens), 0) from gastos_do_dia where pessoa = :p").param("p", pessoa).query(Integer.class).single();
    }

    @Test
    void semATelaDoAssistenteNenhumTokenEGasto() throws Exception {
        String ana = pessoaNova("ana");
        assertThat(reserva(ana, "suporte", 100).getStatus()).isEqualTo(200);
        muda(r -> tela(r, "assistente").add("gerencia"));
        MockHttpServletResponse resposta = reserva(ana, "suporte", 100);
        assertThat(resposta.getStatus()).isEqualTo(403);
        assertThat(le(resposta).path("motivo").asString()).isEqualTo("sem_permissao");
        assertThat(gastoDe(ana)).isEqualTo(100);
        assertThat(resultado(chama(cracha(ana, "assistente", "suporte"), "consultar_pedido", Map.of("pedido", 120)))).isEqualTo("concluído");
    }

    @Test
    void semAConsultaOAssistenteParaNoMeioDaMensagem() throws Exception {
        String ana = pessoaNova("ana");
        assertThat(reserva(ana, "suporte", 100).getStatus()).isEqualTo(200);
        muda(r -> ((ArrayNode) r.at("/equipes/suporte/consultar_pedido/ias")).removeAll().add("claude-code").add("codex"));
        assertThat(mensagem(chama(cracha(ana, "assistente", "suporte"), "consultar_pedido", Map.of("pedido", 120))))
                .isEqualTo("a equipe suporte não pode consultar com a IA assistente");
        MockHttpServletResponse resposta = reserva(ana, "suporte", 100);
        assertThat(resposta.getStatus()).isEqualTo(403);
        assertThat(le(resposta).path("motivo").asString()).as("a sessão continua").isEqualTo("sem_permissao");
        assertThat(painel("/api/eu", ana, "suporte").getStatus()).isEqualTo(200);
    }

    @Test
    void oTetoMenorQueOGastoRecusaAProximaPergunta() throws Exception {
        assertThat(reserva(bruno, "gerencia", 5000).getStatus()).isEqualTo(200);
        muda(r -> ((ObjectNode) r.path("gastos")).put("tokens_por_pessoa_por_dia", 4000));
        assertThat(reserva(bruno, "gerencia", 1).getStatus()).isEqualTo(429);
        JsonNode hoje = le(painel("/api/gastos/hoje", bruno, "gerencia"));
        assertThat(hoje.path("tokens").asInt()).isEqualTo(5000);
        assertThat(hoje.path("teto").asInt()).isEqualTo(4000);
    }

    @Test
    void oFiltroMostraAIaQueSaiuDasRegras() throws Exception {
        chama(cracha(bruno, "codex", "gerencia"), "consultar_pedido", Map.of("pedido", 120));
        muda(r -> {
            ((ArrayNode) r.at("/equipes/gerencia/consultar_pedido/ias")).removeAll().add("claude-code");
            ((ArrayNode) r.at("/equipes/suporte/consultar_pedido/ias")).removeAll().add("claude-code").add("outra-nova");
        });
        assertThat(le(painel("/api/historico", "carla", "auditoria")).path("ias")).extracting(JsonNode::asString)
                .contains("claude-code", "codex", "outra-nova").doesNotContain("painel").doesNotHaveDuplicates();
        assertThat(resultado(chama(cracha(bruno, "codex", "gerencia"), "consultar_pedido", Map.of("pedido", 120)))).isEqualTo("negado");
    }
}
