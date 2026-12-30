package com.exemplo.app.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.exemplo.app.PorteiroTeste;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;

class ReembolsoTests extends PorteiroTeste {

    @Test
    void gerenciaReembolsaESuporteNao() throws Exception {
        long pedido = pedidoNovo("480.00");
        String bruno = pessoaNova("bruno");
        String ana = pessoaNova("ana");

        assertThat(resultado(reembolsa(gerente(bruno), pedido, "50.00"))).isEqualTo("concluído");
        JsonNode negada = reembolsa(cracha(ana, "claude-code", "suporte"), pedido, "50.00");

        assertThat(resultado(negada)).isEqualTo("negado");
        assertThat(mensagem(negada)).isEqualTo("a equipe suporte não pode reembolsar");
        assertThat(eventosDe(bruno)).containsExactly("concluido", "permitido");
        assertThat(eventosDe(ana)).containsExactly("negado");
        assertThat(reembolsosPagos(ana)).isZero();
    }

    @ParameterizedTest
    @CsvSource({"200.00, concluído, 1", "200.01, aguardando, 0", "1000.00, aguardando, 0", "1000.01, negado, 0", "1500.00, negado, 0"})
    void cadaFaixaDeValorTemASuaDecisao(String valor, String esperado, int pagos) throws Exception {
        String bruno = pessoaNova("bruno");
        JsonNode resposta = reembolsa(gerente(bruno), pedidoNovo("2400.00"), valor);

        assertThat(resultado(resposta)).isEqualTo(esperado);
        assertThat(reembolsosPagos(bruno)).isEqualTo(pagos);
        assertThat(resposta.has("solicitacao")).isEqualTo("aguardando".equals(esperado));
    }

    @Test
    void osReembolsosDoMesmoPedidoSomamMesmoDePessoasDiferentes() throws Exception {
        long pedido = pedidoNovo("2400.00");

        assertThat(resultado(reembolsa(gerente(pessoaNova("bruno")), pedido, "150.00"))).isEqualTo("concluído");
        assertThat(resultado(reembolsa(gerente(pessoaNova("marta")), pedido, "150.00"))).isEqualTo("aguardando");
        // 150 pagos e 150 aguardando: mais 700,01 passaria de 1.000.
        assertThat(resultado(reembolsa(gerente(pessoaNova("rui")), pedido, "700.01"))).isEqualTo("negado");
        assertThat(resultado(reembolsa(gerente(pessoaNova("rui")), pedido, "700.00"))).isEqualTo("aguardando");
    }

    @Test
    void solicitacaoVencidaSaiDaSomaNaHora() throws Exception {
        long pedido = pedidoNovo("2400.00");
        JsonNode aberta = reembolsa(gerente(pessoaNova("bruno")), pedido, "900.00");
        assertThat(resultado(reembolsa(gerente(pessoaNova("marta")), pedido, "150.00"))).isEqualTo("negado");

        banco().sql("update solicitacoes set vence_em = now() where id = :id").param("id", UUID.fromString(aberta.path("solicitacao").asString())).update();

        assertThat(resultado(reembolsa(gerente(pessoaNova("marta")), pedido, "150.00"))).isEqualTo("concluído");
    }

    @Test
    void depoisDeMilEurosDiretosNoDiaOProximoEspera() throws Exception {
        String bruno = pessoaNova("bruno");
        for (int i = 0; i < 5; i++) {
            assertThat(resultado(reembolsa(gerente(bruno), pedidoNovo("480.00"), "200.00"))).isEqualTo("concluído");
        }
        JsonNode sexto = reembolsa(gerente(bruno), pedidoNovo("480.00"), "10.00");

        assertThat(resultado(sexto)).isEqualTo("aguardando");
        assertThat(mensagem(sexto)).contains("Já fez 1.000,00 € diretos hoje");
        assertThat(resultado(reembolsa(gerente(pessoaNova("marta")), pedidoNovo("480.00"), "10.00"))).isEqualTo("concluído");
    }

    @Test
    void oDeOntemEODeQuemFoiAprovadoNaoContamNoDia() throws Exception {
        String bruno = pessoaNova("bruno");
        long pedido = pedidoNovo("5000.00");
        banco().sql("insert into reembolsos (id, pedido, valor, pessoa, id_chamada, criado_em) values (gen_random_uuid(), :p, 1000, :b, 'ontem', "
                + "date_trunc('day', now() at time zone 'Europe/Lisbon') at time zone 'Europe/Lisbon' - interval '1 second')")
                .param("p", pedido).param("b", bruno).update();
        JsonNode aberta = reembolsa(gerente(bruno), pedidoNovo("2400.00"), "990.00");
        banco().sql("insert into reembolsos (id, pedido, valor, pessoa, id_chamada, solicitacao_id, criado_em) values (gen_random_uuid(), :p, 990, :b, 'aprovado', :s, now())")
                .param("p", pedido).param("b", bruno).param("s", UUID.fromString(aberta.path("solicitacao").asString())).update();

        assertThat(resultado(reembolsa(gerente(bruno), pedidoNovo("480.00"), "200.00"))).isEqualTo("concluído");
    }

    @Test
    void naoPassaDoValorDoPedidoSomandoOsAnteriores() throws Exception {
        long pedido = pedidoNovo("100.00");
        String bruno = pessoaNova("bruno");
        assertThat(resultado(reembolsa(gerente(bruno), pedido, "60.00"))).isEqualTo("concluído");
        assertThat(resultado(reembolsa(gerente(bruno), pedido, "40.01"))).isEqualTo("negado");
        assertThat(resultado(reembolsa(gerente(bruno), pedido, "40.00"))).isEqualTo("concluído");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "-0.01", "10.005", "1e3", "\"50,00\"", "\"abc\"", "null", "[]", "{}", "true", "99999999999999999999", "1e400000"})
    void valorEstranhoERecusado(String valor) throws Exception {
        String bruno = pessoaNova("bruno");
        String corpo = """
                {"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"reembolsar_pedido",
                 "arguments":{"pedido":%d,"valor":%s,"motivo":"x","id":"a1"}}}""".formatted(pedidoNovo("2400.00"), valor);
        var resposta = mcp(gerente(bruno), corpo);

        // 1e3 é 1000 escrito de outro jeito: é um número válido, e espera aprovação.
        String esperado = "1e3".equals(valor) ? "aguardando" : "negado";
        assertThat(resposta.getStatus()).isEqualTo(200);
        assertThat(resposta.getContentAsString()).contains(esperado);
        assertThat(reembolsosPagos(bruno)).isZero();
    }

    @Test
    void motivoEIdSaoConferidos() throws Exception {
        long pedido = pedidoNovo("480.00");
        String bruno = pessoaNova("bruno");
        List<Map<String, Object>> errados = new ArrayList<>();
        for (Object motivo : new Object[] {"", "   ", "x".repeat(301), 7}) {
            errados.add(reembolso(pedido, 10, "a"));
            errados.getLast().put("motivo", motivo);
        }
        for (Object id : new Object[] {"", "com espaço", "x".repeat(101), 7}) {
            errados.add(reembolso(pedido, 10, "a"));
            errados.getLast().put("id", id);
        }
        for (Map<String, Object> campos : errados) {
            assertThat(resultado(chama(gerente(bruno), "reembolsar_pedido", campos))).as(campos.toString()).isEqualTo("negado");
        }
        Map<String, Object> limite = reembolso(pedido, 10, "b");
        limite.put("motivo", "é".repeat(300));
        assertThat(resultado(chama(gerente(bruno), "reembolsar_pedido", limite))).isEqualTo("concluído");
    }

    /** Regra 1 de nunca.txt. */
    @Test
    void reembolsoNuncaPagoDuasVezes() throws Exception {
        String bruno = gerenteConhecido();
        Map<String, Object> campos = reembolso(pedidoNovo("480.00"), new BigDecimal("50.00"), UUID.randomUUID().toString());
        List<JsonNode> respostas = juntas(Collections.nCopies(20, () -> chama(gerente(bruno), "reembolsar_pedido", campos)));

        assertThat(respostas).allSatisfy(r -> assertThat(r).isEqualTo(respostas.getFirst()));
        assertThat(resultado(respostas.getFirst())).isEqualTo("concluído");
        assertThat(reembolsosPagos(bruno)).isEqualTo(1);
        // O outro é da consulta que apresentou o Bruno.
        assertThat(eventosDe(bruno)).filteredOn("concluido"::equals).hasSize(2);
    }

    @Test
    void repetirAQueEsperaAprovacaoDevolveAMesmaSolicitacao() throws Exception {
        String bruno = gerenteConhecido();
        Map<String, Object> campos = reembolso(pedidoNovo("480.00"), new BigDecimal("300.00"), "o-mesmo");
        List<JsonNode> respostas = juntas(Collections.nCopies(20, () -> chama(gerente(bruno), "reembolsar_pedido", campos)));

        assertThat(respostas).extracting(r -> r.path("solicitacao").asString()).containsOnly(respostas.getFirst().path("solicitacao").asString());
        assertThat(respostas).extracting(PorteiroTeste::resultado).containsOnly("aguardando");
        assertThat(banco().sql("select count(*) from solicitacoes where pessoa = :p").param("p", bruno).query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    void oMesmoIdComOutrosDadosERecusado() throws Exception {
        String bruno = pessoaNova("bruno");
        long pedido = pedidoNovo("480.00");
        chama(gerente(bruno), "reembolsar_pedido", reembolso(pedido, 50, "pago"));
        chama(gerente(bruno), "reembolsar_pedido", reembolso(pedidoNovo("480.00"), 300, "pedido"));

        assertThat(mensagem(chama(gerente(bruno), "reembolsar_pedido", reembolso(pedido, 51, "pago")))).contains("este id já foi usado");
        assertThat(mensagem(chama(gerente(bruno), "reembolsar_pedido", reembolso(pedidoNovo("480.00"), 50, "pago")))).contains("este id já foi usado");
        assertThat(mensagem(chama(gerente(bruno), "reembolsar_pedido", reembolso(pedido, 300, "pedido")))).contains("este id já foi usado");
        assertThat(reembolsosPagos(bruno)).isEqualTo(1);
        // O id vale por pessoa: outra pode usar o mesmo.
        assertThat(resultado(chama(gerente(pessoaNova("marta")), "reembolsar_pedido", reembolso(pedidoNovo("480.00"), 50, "pago")))).isEqualTo("concluído");
    }

    @Test
    void vinteJuntasNuncaPassamDoLimiteDoDia() throws Exception {
        String bruno = gerenteConhecido();
        List<Callable<JsonNode>> tarefas = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            long pedido = pedidoNovo("480.00");
            tarefas.add(() -> reembolsa(gerente(bruno), pedido, "150.00"));
        }
        List<JsonNode> respostas = juntas(tarefas);

        assertThat(totalPago(bruno)).isEqualByComparingTo("900.00");
        assertThat(respostas).filteredOn(r -> "aguardando".equals(resultado(r))).hasSize(14);
    }

    @Test
    void vinteJuntasDePessoasDiferentesNuncaPassamDoLimiteDoPedido() throws Exception {
        long pedido = pedidoNovo("2400.00");
        List<Callable<JsonNode>> tarefas = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            String pessoa = pessoaNova("p");
            tarefas.add(() -> reembolsa(gerente(pessoa), pedido, "90.00"));
        }
        List<JsonNode> respostas = juntas(tarefas);

        // 2 x 90 cabem nos 200 diretos, 9 esperam até 990, e o resto passaria de 1.000.
        assertThat(respostas).filteredOn(r -> "concluído".equals(resultado(r))).hasSize(2);
        assertThat(respostas).filteredOn(r -> "aguardando".equals(resultado(r))).hasSize(9);
        assertThat(respostas).filteredOn(r -> "negado".equals(resultado(r))).hasSize(9);
    }

    /** Sorteia sequências e confere, depois de cada passo, o que tem de valer sempre. */
    @Test
    void emQualquerSequenciaOsLimitesValem() throws Exception {
        long semente = System.nanoTime();
        Random sorteio = new Random(semente);
        for (int rodada = 0; rodada < 8; rodada++) {
            List<String> pessoas = List.of(pessoaNova("a"), pessoaNova("b"));
            List<Long> pedidos = List.of(pedidoNovo("2400.00"), pedidoNovo("350.00"), pedidoNovo("1200.00"));
            for (int passo = 0; passo < 25; passo++) {
                String pessoa = pessoas.get(sorteio.nextInt(2));
                long pedido = pedidos.get(sorteio.nextInt(3));
                BigDecimal valor = BigDecimal.valueOf(1 + sorteio.nextInt(30_000), 2);
                chama(gerente(pessoa), "reembolsar_pedido", reembolso(pedido, valor, "id" + sorteio.nextInt(20)));
                confereLimites(pessoas, pedidos, "semente " + semente + ", rodada " + rodada + ", passo " + passo);
            }
        }
    }

    private void confereLimites(List<String> pessoas, List<Long> pedidos, String onde) {
        for (long pedido : pedidos) {
            BigDecimal pago = soma("select coalesce(sum(valor), 0) from reembolsos where pedido = " + pedido);
            BigDecimal tudo = pago.add(soma("select coalesce(sum(valor), 0) from solicitacoes where pedido = " + pedido));
            BigDecimal valor = soma("select valor from pedidos where numero = " + pedido);
            assertThat(pago).as(onde).isLessThanOrEqualTo(new BigDecimal("200.00"));
            assertThat(tudo).as(onde).isLessThanOrEqualTo(valor.min(new BigDecimal("1000.00")));
        }
        for (String pessoa : pessoas) {
            assertThat(totalPago(pessoa)).as(onde).isLessThanOrEqualTo(new BigDecimal("1000.00"));
            assertThat(soma("select count(*) from reembolsos r join solicitacoes s using (pessoa, id_chamada) where pessoa = '" + pessoa + "'")).as(onde).isZero();
        }
    }

    private BigDecimal soma(String sql) {
        return banco().sql(sql).query(BigDecimal.class).single();
    }

    @Test
    void seARespostaSePerdeARepeticaoEsclareceSemPagarDeNovo() throws Exception {
        String bruno = pessoaNova("bruno");
        RequestPostProcessor cracha = gerente(bruno);
        Map<String, Object> campos = reembolso(pedidoNovo("480.00"), 50, "perdida");
        chama(cracha, "reembolsar_pedido", campos);
        // Como se a execução fosse em outro programa: a decisão ficou, o pagamento foi feito, e o resultado nunca chegou.
        banco().sql("alter table historico disable trigger user").update();
        banco().sql("delete from historico where pessoa = :p and evento = 'concluido'").param("p", bruno).update();
        banco().sql("update historico set quando = quando - interval '61 seconds' where pessoa = :p").param("p", bruno).update();
        banco().sql("alter table historico enable trigger user").update();
        assertThat(historicoDe(bruno).get(0).path("resultadoDesconhecido").asBoolean()).isTrue();

        assertThat(resultado(chama(cracha, "reembolsar_pedido", campos))).isEqualTo("concluído");

        assertThat(reembolsosPagos(bruno)).isEqualTo(1);
        assertThat(eventosDe(bruno)).containsExactly("concluido", "permitido");
        assertThat(historicoDe(bruno).get(1).path("resultadoDesconhecido").asBoolean()).isFalse();
    }
}
