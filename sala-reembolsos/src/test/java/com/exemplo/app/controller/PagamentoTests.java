package com.exemplo.app.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.exemplo.app.SalaTeste;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class PagamentoTests extends SalaTeste {

    private static final String PAGO = "200 {\"resultado\":\"pago\"}";
    private static final String ENCERRADO = "{\"resultado\":\"encerrado\"}";

    @Test
    void oMesmoPagamentoVinteVezesJuntoEPagoUmaVezSo() throws Exception {
        UUID id = UUID.randomUUID();
        long pedido = pedidoNovo();

        List<String> respostas = juntas(Collections.nCopies(20, () -> paga(id, pedido, "50.00", "480.00")));

        assertThat(respostas).containsOnly(PAGO);
        assertThat(pago(pedido)).isEqualTo("50.00");
        assertThat(guardados(id)).isEqualTo(1);
    }

    @Test
    void oMesmoIdComOutrosDadosERecusado() throws Exception {
        UUID id = UUID.randomUUID();
        long pedido = pedidoNovo();
        paga(id, pedido, "50.00", "480.00");

        for (String resposta : List.of(paga(id, pedido, "50.01", "480.00"), paga(id, pedidoNovo(), "50.00", "480.00"))) {
            assertThat(resposta).isEqualTo("409 {\"resultado\":\"outros_dados\"}");
        }
        assertThat(pago(pedido)).isEqualTo("50.00");
    }

    @Test
    void naoPassaDoValorDoPedidoSomandoOsAnteriores() throws Exception {
        long pedido = pedidoNovo();
        assertThat(paga(UUID.randomUUID(), pedido, "60.00", "100.00")).isEqualTo(PAGO);
        assertThat(paga(UUID.randomUUID(), pedido, "40.01", "100.00")).isEqualTo("422 {\"resultado\":\"passa_do_pedido\"}");
        assertThat(paga(UUID.randomUUID(), pedido, "40.00", "100.00")).isEqualTo(PAGO);
    }

    @Test
    void vinteDiferentesJuntosNuncaPassamDoValorDoPedido() throws Exception {
        long pedido = pedidoNovo();

        List<String> respostas = juntas(Collections.nCopies(20, () -> paga(UUID.randomUUID(), pedido, "30.00", "100.00")));

        assertThat(respostas).filteredOn(PAGO::equals).hasSize(3);
        assertThat(pago(pedido)).isEqualTo("90.00");
    }

    /** Regra 7 de nunca.txt. */
    @Test
    void encerradoNuncaEPago() throws Exception {
        UUID id = UUID.randomUUID();
        long pedido = pedidoNovo();

        assertThat(encerra(id)).isEqualTo("200 " + ENCERRADO);
        assertThat(paga(id, pedido, "50.00", "480.00")).isEqualTo("409 " + ENCERRADO);
        assertThat(encerra(id)).isEqualTo("200 " + ENCERRADO);
        assertThat(paga(id, pedido, "50.00", "480.00")).isEqualTo("409 " + ENCERRADO);
        assertThat(pago(pedido)).isEqualTo("0");
    }

    @Test
    void encerrarOQueJaFoiPagoDizQueFoiPago() throws Exception {
        UUID id = UUID.randomUUID();
        long pedido = pedidoNovo();
        paga(id, pedido, "50.00", "480.00");

        assertThat(encerra(id)).isEqualTo(PAGO);
        assertThat(paga(id, pedido, "50.00", "480.00")).isEqualTo(PAGO);
        assertThat(pago(pedido)).isEqualTo("50.00");
    }

    /** Pagar e encerrar juntos: vale quem chegou primeiro, e todos ouvem a mesma coisa. */
    @Test
    void pagarEEncerrarAoMesmoTempoNuncaSeContradizem() throws Exception {
        for (int rodada = 0; rodada < 30; rodada++) {
            UUID id = UUID.randomUUID();
            long pedido = pedidoNovo();
            List<Callable<String>> tarefas = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                tarefas.add(() -> paga(id, pedido, "50.00", "480.00"));
                tarefas.add(() -> encerra(id));
            }
            List<String> respostas = juntas(tarefas);

            boolean pago = "50.00".equals(pago(pedido));
            assertThat(respostas).as("rodada " + rodada).allSatisfy(r -> assertThat(r).endsWith(pago ? "{\"resultado\":\"pago\"}" : ENCERRADO));
        }
    }

    @Test
    void oBancoRecusaMudarOuApagarUmPagamento() throws Exception {
        paga(UUID.randomUUID(), pedidoNovo(), "50.00", "480.00");
        for (String comando : List.of("update pagamentos set valor = 1", "delete from pagamentos", "truncate pagamentos", "drop table pagamentos",
                "alter table pagamentos disable trigger user")) {
            assertThatThrownBy(() -> banco.sql(comando).update()).as(comando).hasMessageContaining("pagamentos");
        }
        // Nem o dono das tabelas consegue por engano.
        for (String comando : List.of("update pagamentos set valor = 1", "delete from pagamentos", "truncate pagamentos")) {
            assertThatThrownBy(() -> donoDoBanco().sql(comando).update()).as(comando).hasMessageContaining("não pode ser alterado nem apagado");
        }
    }

    @Test
    void bancoComDefeitoVira503ENadaEPago() throws Exception {
        UUID id = UUID.randomUUID();
        long pedido = pedidoNovo();
        donoDoBanco().sql("alter table pagamentos rename to pagamentos_escondida").update();
        try {
            assertThat(paga(id, pedido, "50.00", "480.00")).startsWith("503").doesNotContain("SQL", "relation");
            assertThat(encerra(id)).startsWith("503");
        } finally {
            donoDoBanco().sql("alter table pagamentos_escondida rename to pagamentos").update();
        }
        assertThat(guardados(id)).isZero();
    }

    private static JdbcClient donoDoBanco() {
        return JdbcClient.create(new DriverManagerDataSource(
                System.getenv("SPRING_DATASOURCE_URL"), System.getenv("SPRING_DATASOURCE_USERNAME"), ""));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "null", "[]", "{}", "{\"id\":", "{\"id\":\"x\",\"pedido\":1,\"valor\":\"1.00\",\"valor_do_pedido\":\"9.00\"}",
        "{\"id\":\"ID\",\"pedido\":0,\"valor\":\"1.00\",\"valor_do_pedido\":\"9.00\"}", "{\"id\":\"ID\",\"pedido\":1,\"valor\":\"0.00\",\"valor_do_pedido\":\"9.00\"}",
        "{\"id\":\"ID\",\"pedido\":1,\"valor\":\"-1.00\",\"valor_do_pedido\":\"9.00\"}", "{\"id\":\"ID\",\"pedido\":1,\"valor\":\"1.001\",\"valor_do_pedido\":\"9.00\"}",
        "{\"id\":\"ID\",\"pedido\":1,\"valor\":\"1.00\"}", "{\"id\":\"ID\",\"valor\":\"1.00\",\"valor_do_pedido\":\"9.00\"}",
        "{\"id\":\"ID\",\"pedido\":1,\"valor\":\"1e3\",\"valor_do_pedido\":\"9000.00\"}"})
    void corpoErradoVira400SemDetalheInterno(String corpo) throws Exception {
        var resposta = envia("/pagamentos", CENTRAL.prova(), corpo.replace("ID", UUID.randomUUID().toString()));

        assertThat(resposta.getStatus()).as(resposta.getContentAsString()).isEqualTo(400);
        assertThat(resposta.getContentAsString()).doesNotContain("Exception", "jackson", "com.exemplo");
    }

    @Test
    void enderecoErradoMetodoErradoECorpoGrande() throws Exception {
        String prova = CENTRAL.prova();
        assertThat(envia("/outra", prova, null).getStatus()).isEqualTo(404);
        assertThat(envia("/pagamentos/1/encerrar", prova, null).getStatus()).isEqualTo(400);
        assertThat(mvc.perform(get("/pagamentos").header("X-Prova", prova)).andReturn().getResponse().getStatus()).isEqualTo(405);
        assertThat(envia("/pagamentos", prova, "{\"id\":\"" + "x".repeat(70_000) + "\"}").getStatus()).isEqualTo(413);
    }
}
