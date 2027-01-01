package com.exemplo.app.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.exemplo.app.RegrasTeste;
import java.sql.Connection;
import java.time.Duration;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/** O que a revisão de segurança da entrega 7 conseguiu quebrar: a permissão lida antes da trava e as regras lidas sem rigor. */
class FalhasDeSegurancaRegrasTests extends RegrasTeste {

    private static final Consumer<ObjectNode> BLOQUEIOS_SO_DA_DIRECAO = r -> ((ObjectNode) r.path("telas")).putArray("bloqueios").add("direcao");

    /** Quantos pedidos estão parados na fila da trava das ações. */
    private void esperaNaFila(int quantos) throws Exception {
        long limite = System.nanoTime() + Duration.ofSeconds(2).toNanos();
        while (banco().sql("select count(*) from pg_locks where locktype = 'advisory' and not granted "
                + "and database = (select oid from pg_database where datname = current_database())").query(Integer.class).single() != quantos) {
            assertThat(System.nanoTime()).as("esperando " + quantos + " na fila").isLessThan(limite);
            Thread.sleep(10);
        }
    }

    /** O pedido passa pela conferência da porta com as regras antigas e, quando a trava chega, já valem as da proposta. */
    private MockHttpServletResponse enquantoAsRegrasMudam(Consumer<ObjectNode> muda, Callable<MockHttpServletResponse> pedido) throws Exception {
        String proposta = proposto(muda);
        try (ExecutorService grupo = Executors.newFixedThreadPool(2); Connection emCurso = donoDasTabelas().getConnection()) {
            emCurso.setAutoCommit(false);
            emCurso.createStatement().execute("select pg_advisory_xact_lock_shared(1, 0)");
            Future<MockHttpServletResponse> aprovacao = grupo.submit(() -> resolve(proposta, "aprovar", "elisa", "direcao"));
            esperaNaFila(1);
            Future<MockHttpServletResponse> resposta = grupo.submit(pedido);
            esperaNaFila(2);
            emCurso.commit();
            assertThat(aprovacao.get().getStatus()).isEqualTo(200);
            return resposta.get();
        }
    }

    private MockHttpServletResponse bloqueio(String tipo, String alvo) throws Exception {
        return envia("/api/bloqueios", "{\"tipo\":\"" + tipo + "\",\"alvo\":\"" + alvo + "\",\"motivo\":\"corrida\"}", "diego", "seguranca");
    }

    private int bloqueiosAtivos(String alvo) throws Exception {
        int quantos = 0;
        for (JsonNode b : le(painel("/api/bloqueios", "elisa", "direcao")).path("bloqueios")) {
            quantos += b.toString().contains("\"" + alvo + "\"") ? 1 : 0;
        }
        return quantos;
    }

    private void semPermissao(MockHttpServletResponse resposta) throws Exception {
        assertThat(resposta.getStatus()).as(resposta.getContentAsString()).isEqualTo(403);
        assertThat(le(resposta).path("motivo").asString()).isEqualTo("sem_permissao");
    }

    @Test
    void quemPerdeATelaDeBloqueiosDuranteATravaNaoPodeBloquear() throws Exception {
        painel("/api/eu", bruno, "gerencia");
        semPermissao(enquantoAsRegrasMudam(BLOQUEIOS_SO_DA_DIRECAO, () -> bloqueio("pessoa", bruno)));
        assertThat(bloqueiosAtivos(bruno)).isZero();
    }

    @Test
    void quemPerdeATelaDeBloqueiosDuranteATravaNaoPodeDesbloquear() throws Exception {
        String rita = pessoaNova("rita");
        painel("/api/eu", rita, "gerencia");
        String id = le(bloqueio("pessoa", rita)).path("id").asString();
        semPermissao(enquantoAsRegrasMudam(BLOQUEIOS_SO_DA_DIRECAO,
                () -> envia("/api/bloqueios/" + id + "/desbloquear", "{\"motivo\":\"corrida\"}", "diego", "seguranca")));
        assertThat(bloqueiosAtivos(rita)).isEqualTo(1);
    }

    @Test
    void aIaQueSaiDasRegrasDuranteATravaJaNaoSeBloqueia() throws Exception {
        MockHttpServletResponse resposta = enquantoAsRegrasMudam(r -> r.path("equipes").forEach(equipe -> equipe.forEach(acao -> {
            ArrayNode ias = (ArrayNode) acao.path("ias");
            ias.removeIf(ia -> "codex".equals(ia.asString()));
        })), () -> bloqueio("ia", "codex"));
        assertThat(resposta.getStatus()).as(resposta.getContentAsString()).isEqualTo(400);
        assertThat(le(resposta).path("detail").asString()).contains("codex não está nas regras");
    }

    @Test
    void propostaRecusaChaveDuplicada() throws Exception {
        String certa = proposta(r -> reembolso(r).put("valor_direto", "200.00"));
        String duasVezes = certa.replace("\"valor_direto\":\"200.00\"", "\"valor_direto\":\"200.00\",\"valor_direto\":\"300.00\"");
        assertThat(duasVezes).isNotEqualTo(certa);
        for (String corpo : new String[] {duasVezes, certa.replaceFirst("\\{", "{\"regras\":{},"), certa.replaceFirst("\\{", "{\"motivo\":\"outro\",")}) {
            MockHttpServletResponse resposta = propoe(corpo, bruno, "gerencia");
            assertThat(resposta.getStatus()).as(resposta.getContentAsString()).isEqualTo(400);
        }
        assertThat(regras().path("proposta").isNull()).isTrue();
    }

    /** O número chega à conferência como foi escrito. Lido como double, cada um destes virava um valor aceito. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "valor_com_aprovacao | 1000000.00000000001    | passa de 1.000.000,00 €",
        "valor_direto        | 300.00000000000000001  | mais de duas casas",
        "valor_direto        | 1e-400                 | mais de duas casas",
        "valor_direto        | -1e-400                | não pode ser negativo"})
    void propostaRecusaDecimalArredondadoPorDouble(String campo, String valor, String problema) throws Exception {
        MockHttpServletResponse resposta = propoe(proposta(r -> reembolso(r).put(campo, "AQUI")).replace("\"AQUI\"", valor), bruno, "gerencia");
        assertThat(resposta.getStatus()).as(resposta.getContentAsString()).isEqualTo(422);
        assertThat(le(resposta).path("campo").asString()).isEqualTo("equipes.gerencia.reembolsar_pedido." + campo);
        assertThat(le(resposta).path("problema").asString()).contains(problema);
    }

    @ParameterizedTest
    @CsvSource({"1e9999999999", "1e-2147483648", "1e999999999"})
    void expoenteEnormeERecusadoSemDerrubarNada(String valor) throws Exception {
        MockHttpServletResponse resposta = propoe(proposta(r -> reembolso(r).put("valor_direto", "AQUI")).replace("\"AQUI\"", valor), bruno, "gerencia");
        assertThat(resposta.getStatus()).as(resposta.getContentAsString()).isIn(400, 422);
    }
}
