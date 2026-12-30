package com.exemplo.app.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.exemplo.app.PorteiroTeste;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** SPEC 4.2 ("tudo vai para o histórico") e 4.6 (evento "falhou"): com o banco no ar, uma ação que falhou precisa deixar rastro. */
class FalhaNoHistoricoTests extends PorteiroTeste {

    private static Connection conecta() throws SQLException {
        Connection outro = DriverManager.getConnection(System.getenv("SPRING_DATASOURCE_URL"), System.getenv("SPRING_DATASOURCE_USERNAME"), "");
        outro.setAutoCommit(false);
        return outro;
    }

    private static Connection segura(long pedido) throws SQLException {
        Connection outro = conecta();
        outro.createStatement().execute("select 1 from pedidos where numero = " + pedido + " for update");
        return outro;
    }

    @Test
    void aChamadaQueFalhouApareceNoHistorico() throws Exception {
        String bruno = pessoaNova("bruno");
        long pedido = pedidoNovo("480.00");
        try (Connection outro = segura(pedido)) {
            assertThat(resultado(reembolsa(gerente(bruno), pedido, "10.00"))).isEqualTo("falhou");
        }
        assertThat(eventosDe(bruno)).contains("falhou");
    }

    @Test
    void aAprovacaoQueFalhouApareceNoHistorico() throws Exception {
        String bruno = pessoaNova("bruno");
        long pedido = pedidoNovo("480.00");
        String aberta = solicitacaoNova(bruno, pedido, "300.00");
        try (Connection outro = segura(pedido)) {
            assertThat(aprova(aberta).getStatus()).isEqualTo(503);
        }
        assertThat(banco().sql("select evento from historico where solicitacao_id = :s or parametros->>'solicitacao' = :t order by id")
                .param("s", UUID.fromString(aberta)).param("t", aberta).query(String.class).list()).contains("falhou");
    }

    private static Connection seguraBloqueios() throws SQLException {
        Connection outro = conecta();
        outro.createStatement().execute("select pg_advisory_xact_lock(1, 0)");
        return outro;
    }

    private JsonNode ultimaDe(String pessoa) throws Exception {
        return historicoDe(pessoa).get(0);
    }

    @Test
    void aRepeticaoSeJuntaAFalhaEPagaUmaVez() throws Exception {
        String bruno = pessoaNova("bruno");
        long pedido = pedidoNovo("480.00");
        Map<String, Object> campos = reembolso(pedido, 10, "id-1");
        try (Connection outro = segura(pedido)) {
            assertThat(resultado(chama(gerente(bruno), "reembolsar_pedido", campos))).isEqualTo("falhou");
        }
        JsonNode falha = ultimaDe(bruno);
        assertThat(falha.at("/parametros/valor").asString()).isEqualTo("10");
        assertThat(falha.path("ia").asString()).isEqualTo("claude-code");
        assertThat(falha.path("ferramenta").asString()).isEqualTo("reembolsar_pedido");
        assertThat(falha.path("motivo").asString()).contains("falhou antes de confirmar").doesNotContain("SQL", "lock", "Exception");

        assertThat(resultado(chama(gerente(bruno), "reembolsar_pedido", campos))).isEqualTo("concluído");

        assertThat(json.readTree(painel("/api/historico/" + falha.path("id").asLong(), "carla", "auditoria").getContentAsString()))
                .extracting(l -> l.path("evento").asString()).containsExactly("falhou", "permitido", "concluido");
        assertThat(reembolsosPagos(bruno)).isEqualTo(1);
    }

    /** A conexão caiu na hora de gravar: o reembolso foi pago, e a central só soube dizer que falhou. */
    @Test
    void pagoComFalhaPorCimaARepeticaoGravaConcluido() throws Exception {
        String bruno = pessoaNova("bruno");
        Map<String, Object> campos = reembolso(pedidoNovo("480.00"), 10, "id-1");
        chama(gerente(bruno), "reembolsar_pedido", campos);
        banco().sql("insert into historico (chamada_id, quando, pessoa, ia, ferramenta, evento, motivo, versao_regras) "
                + "select chamada_id, now(), pessoa, ia, ferramenta, 'falhou', 'teste', versao_regras from historico where pessoa = :p and evento = 'concluido'")
                .param("p", bruno).update();

        assertThat(resultado(chama(gerente(bruno), "reembolsar_pedido", campos))).isEqualTo("concluído");
        assertThat(eventosDe(bruno)).containsExactly("concluido", "falhou", "concluido", "permitido");
        // Esclarecido, volta a ser só uma repetição.
        chama(gerente(bruno), "reembolsar_pedido", campos);
        assertThat(eventosDe(bruno).getFirst()).isEqualTo("permitido");
        assertThat(reembolsosPagos(bruno)).isEqualTo(1);
    }

    @Test
    void ferramentaQueNaoExisteTambemDeixaAFalha() throws Exception {
        String bruno = pessoaNova("bruno");
        try (Connection outro = seguraBloqueios()) {
            mcp(gerente(bruno), "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":\"apagar_tudo\"}}");
        }
        assertThat(eventosDe(bruno)).containsExactly("falhou");
        assertThat(ultimaDe(bruno).path("ferramenta").asString()).isEqualTo("apagar_tudo");
    }

    @Test
    void negarBloquearEDesbloquearQueFalharamAparecemNoHistorico() throws Exception {
        String elisa = pessoaNova("elisa");
        String diego = pessoaNova("diego");
        String alvo = gerenteConhecido();
        String aberta = solicitacaoNova(alvo, pedidoNovo("480.00"), "300.00");
        String bloqueio = UUID.randomUUID().toString();
        try (Connection outro = seguraBloqueios()) {
            assertThat(envia("/api/solicitacoes/" + aberta + "/negar", null, elisa, "direcao").getStatus()).isEqualTo(503);
            assertThat(envia("/api/bloqueios", "{\"tipo\":\"pessoa\",\"alvo\":\"" + alvo + "\",\"motivo\":\"x\"}", diego, "seguranca").getStatus())
                    .isEqualTo(503);
            assertThat(envia("/api/bloqueios/" + bloqueio + "/desbloquear", "{\"motivo\":\"x\"}", diego, "seguranca").getStatus()).isEqualTo(503);
        }
        JsonNode negar = ultimaDe(elisa);
        assertThat(negar.path("evento").asString()).isEqualTo("falhou");
        assertThat(negar.path("motivo").asString()).startsWith("Negar:");
        assertThat(negar.at("/parametros/solicitacao").asString()).isEqualTo(aberta);
        assertThat(negar.at("/parametros/valor").asString()).isEqualTo("300.00");
        JsonNode doDiego = historicoDe(diego);
        assertThat(doDiego).extracting(l -> l.path("evento").asString()).containsExactly("falhou", "falhou");
        assertThat(doDiego.get(1).path("motivo").asString()).startsWith("Bloquear:");
        assertThat(doDiego.get(1).at("/parametros/alvo").asString()).isEqualTo(alvo);
        assertThat(doDiego.get(0).path("motivo").asString()).startsWith("Desbloquear:");
        assertThat(doDiego.get(0).at("/parametros/bloqueio").asString()).isEqualTo(bloqueio);
    }

    /** A porta do painel também lê o banco, antes de a rota começar. Só olhar uma tela não é ação, e não deixa linha. */
    @Test
    void aFalhaNaPortaDoPainelTambemApareceNoHistorico() throws Exception {
        String elisa = pessoaNova("elisa");
        banco().sql("alter table bloqueios rename to bloqueios_escondida").update();
        try {
            assertThat(envia("/api/solicitacoes/nao-e-um-id/aprovar", null, elisa, "direcao").getStatus()).isEqualTo(503);
            assertThat(envia("/api/bloqueios", "{}", elisa, "seguranca").getStatus()).isEqualTo(503);
            assertThat(painel("/api/solicitacoes", elisa, "direcao").getStatus()).isEqualTo(503);
        } finally {
            banco().sql("alter table bloqueios_escondida rename to bloqueios").update();
        }
        assertThat(eventosDe(elisa)).containsExactly("falhou", "falhou");
        assertThat(historicoDe(elisa).get(1).at("/parametros/solicitacao").asString()).isEqualTo("nao-e-um-id");
    }
}
