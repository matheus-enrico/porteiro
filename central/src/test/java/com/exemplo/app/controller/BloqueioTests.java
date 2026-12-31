package com.exemplo.app.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.exemplo.app.PorteiroTeste;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;

/** O que um bloqueio já gravado impede. Bloquear pela rota está em BloquearTests. */
class BloqueioTests extends PorteiroTeste {

    private static final String LISTA = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/list\"}";

    @Autowired
    private PlatformTransactionManager transacoes;
    @Autowired
    private JdbcClient daCentral;

    /** Regra 4 de nunca.txt. */
    @Test
    void bloqueadoNaoExecutaNada() throws Exception {
        String bruno = pessoaNova("bruno");
        long pedido = pedidoNovo("480.00");
        assertThat(resultado(reembolsa(gerente(bruno), pedido, "10.00"))).isEqualTo("concluído");
        bloqueia("pessoa", bruno);

        assertThat(mensagem(reembolsa(gerente(bruno), pedido, "10.00"))).isEqualTo("você está bloqueado pela segurança");
        assertThat(resultado(reembolsa(gerente(bruno), pedido, "300.00"))).isEqualTo("negado");
        assertThat(resultado(chama(gerente(bruno), "consultar_pedido", Map.of("pedido", pedido)))).isEqualTo("negado");
        assertThat(mcp(gerente(bruno), LISTA).getContentAsString()).contains("\"tools\":[]");
        assertThat(reembolsosPagos(bruno)).isEqualTo(1);
        assertThat(eventosDe(bruno)).startsWith("negado", "negado", "negado");

        desbloqueia(bruno);
        assertThat(resultado(reembolsa(gerente(bruno), pedido, "10.00"))).isEqualTo("concluído");
    }

    @Test
    void valeTambemParaAIaEParaAFerramenta() throws Exception {
        String ana = pessoaNova("ana");
        try {
            bloqueia("ia", "codex");
            assertThat(mensagem(chama(cracha(ana, "codex", "suporte"), "consultar_pedido", Map.of("pedido", 120)))).isEqualTo("a IA codex está bloqueada pela segurança");
            assertThat(resultado(chama(cracha(ana, "claude-code", "suporte"), "consultar_pedido", Map.of("pedido", 120)))).isEqualTo("concluído");
        } finally {
            desbloqueia("codex");
        }
        try {
            bloqueia("ferramenta", "consultar_pedido");
            assertThat(mensagem(chama(cracha(ana, "claude-code", "suporte"), "consultar_pedido", Map.of("pedido", 120)))).contains("ferramenta consultar_pedido está bloqueada");
        } finally {
            desbloqueia("consultar_pedido");
        }
        // Um nome igual em outro tipo não bloqueia ninguém por engano.
        bloqueia("ferramenta", ana);
        assertThat(resultado(chama(cracha(ana, "claude-code", "suporte"), "consultar_pedido", Map.of("pedido", 120)))).isEqualTo("concluído");
    }

    @Test
    void aListaSoTrazOQueNaoEstaBloqueado() throws Exception {
        String bruno = pessoaNova("bruno");
        // Um nome igual em outro tipo não esconde nada.
        bloqueia("ferramenta", bruno);
        assertThat(mcp(gerente(bruno), LISTA).getContentAsString()).contains("consultar_pedido", "reembolsar_pedido", "ver_solicitacao");
        try {
            bloqueia("ferramenta", "reembolsar_pedido");
            assertThat(mcp(gerente(bruno), LISTA).getContentAsString()).contains("consultar_pedido", "ver_solicitacao").doesNotContain("reembolsar_pedido");
        } finally {
            desbloqueia("reembolsar_pedido");
        }
        try {
            bloqueia("ia", "claude-code");
            assertThat(mcp(gerente(bruno), LISTA).getContentAsString()).contains("\"tools\":[]");
        } finally {
            desbloqueia("claude-code");
        }
    }

    @Test
    void pessoaBloqueadaPerdeOPainel() throws Exception {
        String carla = pessoaNova("carla");
        assertThat(painel("/api/eu", carla, "auditoria").getStatus()).isEqualTo(200);
        bloqueia("pessoa", carla);
        for (String rota : List.of("/api/eu", "/api/historico", "/api/historico/1", "/api/historico/pessoas")) {
            var resposta = painel(rota, carla, "auditoria");
            assertThat(resposta.getStatus()).as(rota).isEqualTo(403);
            assertThat(json.readTree(resposta.getContentAsString()).path("motivo").asString()).isEqualTo("pessoa_bloqueada");
        }
    }

    /** Quem bloqueia segura a trava sozinho: a chamada que chega no meio espera, e já encontra o bloqueio. */
    @Test
    void chamadaNoMesmoInstanteDoBloqueioNaoPassa() throws Exception {
        String bruno = pessoaNova("bruno");
        long pedido = pedidoNovo("480.00");
        assertThat(resultado(duranteOBloqueioDe(bruno, () -> reembolsa(gerente(bruno), pedido, "50.00")))).isEqualTo("negado");
        assertThat(reembolsosPagos(bruno)).isZero();
    }

    @Test
    void aprovacaoNoMesmoInstanteDoBloqueioNaoPaga() throws Exception {
        String bruno = pessoaNova("bruno");
        String id = solicitacaoNova(bruno, pedidoNovo("480.00"), "300.00");
        assertThat(duranteOBloqueioDe(bruno, () -> aprova(id)).getStatus()).isEqualTo(409);
        assertThat(reembolsosPagos(bruno)).isZero();
    }

    private <T> T duranteOBloqueioDe(String pessoa, Callable<T> acao) throws Exception {
        CountDownLatch travado = new CountDownLatch(1);
        CountDownLatch podeGravar = new CountDownLatch(1);
        try (ExecutorService grupo = Executors.newFixedThreadPool(2)) {
            Future<?> bloqueio = grupo.submit(() -> new TransactionTemplate(transacoes).executeWithoutResult(t -> {
                daCentral.sql("select pg_advisory_xact_lock(1, 0)").query((r, n) -> n).list();
                travado.countDown();
                espera(podeGravar);
                daCentral.sql("insert into bloqueios (id, tipo, alvo, motivo, bloqueado_por, bloqueado_em) values (:i, 'pessoa', :b, 'teste', 'diego', now())")
                        .param("i", UUID.randomUUID()).param("b", pessoa).update();
            }));
            espera(travado);
            Future<T> chamada = grupo.submit(acao);
            Thread.sleep(300);
            assertThat(chamada.isDone()).isFalse();
            podeGravar.countDown();
            bloqueio.get();
            return chamada.get();
        }
    }

    private static void espera(CountDownLatch sinal) {
        try {
            assertThat(sinal.await(5, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }
}
