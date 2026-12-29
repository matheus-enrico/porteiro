package com.exemplo.app.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.exemplo.app.PorteiroTeste;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.JsonNode;

/** Quem tenta aprovar, negar ou ver sem poder, e o que acontece quando tudo vem junto. */
class SegurancaAprovacaoTests extends PorteiroTeste {

    /** O painel só encerra a sessão com o 403: um 400 pelo motivo comprido deixaria a pessoa bloqueada lá dentro. */
    @Test
    void bloqueadoAoNegarComMotivoLongoRecebe403() throws Exception {
        String bruno = pessoaNova("bruno");
        String elisa = pessoaNova("elisa");
        String id = solicitacaoNova(bruno, pedidoNovo("480.00"), "300.00");
        bloqueia("pessoa", elisa);

        MockHttpServletResponse resposta = envia("/api/solicitacoes/" + id + "/negar",
                "{\"motivo\":\"" + "x".repeat(301) + "\"}", elisa, "direcao");

        assertThat(resposta.getStatus()).as(resposta.getContentAsString()).isEqualTo(403);
        assertThat(json.readTree(resposta.getContentAsString()).path("bloqueada").asBoolean()).isTrue();
    }

    @Test
    void bloqueadoRecebe403MesmoComDadoMalformado() throws Exception {
        String elisa = pessoaNova("elisa");
        String carla = pessoaNova("carla");
        bloqueia("pessoa", elisa);
        bloqueia("pessoa", carla);
        String id = UUID.randomUUID().toString();

        List<MockHttpServletResponse> respostas = List.of(
                envia("/api/solicitacoes/" + id + "/negar", "{\"motivo\":", elisa, "direcao"),
                envia("/api/solicitacoes/nao-e-id/aprovar", "", elisa, "direcao"),
                painel("/api/solicitacoes?pagina=x", elisa, "direcao"),
                painel("/api/historico?dias=x", carla, "auditoria"),
                painel("/api/historico/x", carla, "auditoria"));

        for (MockHttpServletResponse resposta : respostas) {
            assertThat(resposta.getStatus()).as(resposta.getContentAsString()).isEqualTo(403);
            assertThat(json.readTree(resposta.getContentAsString()).path("bloqueada").asBoolean()).isTrue();
        }
    }

    @Test
    void semPermissaoAoNegarComMotivoLongoRecebe403() throws Exception {
        String bruno = pessoaNova("bruno");
        String id = solicitacaoNova(bruno, pedidoNovo("480.00"), "300.00");

        for (String equipe : List.of("suporte", "gerencia", "auditoria", "seguranca")) {
            MockHttpServletResponse resposta = envia("/api/solicitacoes/" + id + "/negar",
                    "{\"motivo\":\"" + "x".repeat(301) + "\"}", pessoaNova("intruso"), equipe);
            assertThat(resposta.getStatus()).as(equipe + ": " + resposta.getContentAsString()).isEqualTo(403);
        }
    }

    @Test
    void verSolicitacaoRespeitaIaEBloqueios() throws Exception {
        String bruno = pessoaNova("bruno");
        String id = solicitacaoNova(bruno, pedidoNovo("480.00"), "300.00");

        assertThat(situacaoVistaPor(cracha(bruno, "codex", "gerencia"), id))
                .isEqualTo("a equipe gerencia não pode ver solicitações com a IA codex");

        bloqueia("pessoa", bruno);
        assertThat(situacaoVistaPor(gerente(bruno), id)).isEqualTo("você está bloqueado pela segurança");
        desbloqueia(bruno);

        try {
            bloqueia("ferramenta", "ver_solicitacao");
            assertThat(situacaoVistaPor(gerente(bruno), id)).contains("ferramenta ver_solicitacao está bloqueada");
        } finally {
            desbloqueia("ver_solicitacao");
        }
    }

    @Test
    void aprovacaoConferidaContraBloqueioDeIaEFerramenta() throws Exception {
        String bruno = pessoaNova("bruno");
        String s1 = solicitacaoNova(bruno, pedidoNovo("480.00"), "300.00");
        String s2 = solicitacaoNova(bruno, pedidoNovo("480.00"), "300.00");

        try {
            bloqueia("ia", "claude-code");
            MockHttpServletResponse r1 = aprova(s1);
            assertThat(r1.getStatus()).as(r1.getContentAsString()).isEqualTo(409);
            assertThat(r1.getContentAsString()).contains("claude-code está bloqueada");
        } finally {
            desbloqueia("claude-code");
        }

        try {
            bloqueia("ferramenta", "reembolsar_pedido");
            MockHttpServletResponse r2 = aprova(s2);
            assertThat(r2.getStatus()).as(r2.getContentAsString()).isEqualTo(409);
            assertThat(r2.getContentAsString()).contains("reembolsar_pedido está bloqueada");
        } finally {
            desbloqueia("reembolsar_pedido");
        }
        assertThat(reembolsosPagos(bruno)).isZero();
    }

    @Test
    void duasAprovacoesDePessoasDiferentesNoMesmoPedidoNaoPassamDoLimite() throws Exception {
        String bruno = gerenteConhecido();
        String marta = gerenteConhecido();
        long pedido = pedidoNovo("2400.00");
        String s1 = solicitacaoNova(bruno, pedido, "600.00");
        String s2 = solicitacaoNova(marta, pedido, "400.00");
        // Coloca um reembolso anterior de 100 para a soma dos dois (600+400+100=1100) passar de 1.000.
        banco().sql("insert into reembolsos (id, pedido, valor, pessoa, id_chamada, criado_em) values (gen_random_uuid(), :p, 100.00, 'outra', gen_random_uuid()::text, now())")
                .param("p", pedido).update();

        List<MockHttpServletResponse> respostas = juntas(List.of(() -> aprova(s1), () -> aprova(s2)));

        assertThat(respostas).filteredOn(r -> r.getStatus() == 200).hasSize(1);
        assertThat(respostas).filteredOn(r -> r.getStatus() == 409).hasSize(1);
        BigDecimal soma = banco().sql("select coalesce(sum(valor), 0) from reembolsos where pedido = :p")
                .param("p", pedido).query(BigDecimal.class).single();
        assertThat(soma).isLessThanOrEqualTo(new BigDecimal("1000.00"));
    }

    @Test
    void aprovacaoERepeticaoDaIaJuntasPagamUmaVezSo() throws Exception {
        String bruno = gerenteConhecido();
        long pedido = pedidoNovo("480.00");
        Map<String, Object> campos = reembolso(pedido, new BigDecimal("300.00"), "id-corrida-" + UUID.randomUUID());
        String id = chama(gerente(bruno), "reembolsar_pedido", campos).path("solicitacao").asString();

        List<Callable<Object>> tarefas = List.of(
                () -> aprova(id),
                () -> chama(gerente(bruno), "reembolsar_pedido", campos),
                () -> chama(gerente(bruno), "reembolsar_pedido", campos));
        juntas(tarefas);

        assertThat(reembolsosPagos(bruno)).isEqualTo(1);
        assertThat(totalPago(bruno)).isEqualByComparingTo("300.00");
    }

    @Test
    void motivoDaNegacaoNaoGravaCrachaNemControleInvisivelNoHistorico() throws Exception {
        String bruno = pessoaNova("bruno");
        String id = solicitacaoNova(bruno, pedidoNovo("480.00"), "300.00");
        MockHttpServletResponse r = nega(id, "{\"motivo\":\"Com \u202EeyJhbGciOiJSUzI1NiJ9.eyJzdWIiOiIxIn0.c2VncmVkbw e Bearer segredo123\"}");
        assertThat(r.getStatus()).isEqualTo(200);

        JsonNode linhas = json.readTree(painel("/api/historico?pessoa=elisa&evento=negado", "carla", "auditoria").getContentAsString()).path("linhas");
        String motivoGravado = linhas.get(0).path("motivo").asString();
        assertThat(motivoGravado).doesNotContain("eyJhbGci").doesNotContain("segredo123").doesNotContain("\u202E");
        assertThat(motivoGravado).contains("[crachá apagado]");
    }
}
