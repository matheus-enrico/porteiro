package com.exemplo.app.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.exemplo.app.PorteiroTeste;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

/** Números feitos para estourar a memória ou a conta da central. */
class SecurancaExploracaoTests extends PorteiroTeste {

    /**
     * 1e2147483647 tem precision=1 e scale=-2147483647: em int, precision - scale estoura para Integer.MIN_VALUE,
     * Math.abs(Integer.MIN_VALUE) continua negativo e passa pelo limite de 20 de Entrada.simples, chamando toPlainString().
     */
    @Test
    void numeroComExpoenteNoLimiteDeIntNaoDerrubaACentral() throws Exception {
        String ana = pessoaNova("ana");
        String corpo = """
                {"jsonrpc":"2.0","id":1,"method":"tools/call",
                 "params":{"name":"consultar_pedido","arguments":{"pedido":1e2147483647}}}""";

        MockHttpServletResponse resposta = mcp(cracha(ana, "claude-code", "suporte"), corpo);

        assertThat(resposta.getStatus()).as(resposta.getContentAsString()).isIn(200, 400);
        assertThat(resposta.getContentAsString()).contains("negado");
    }

    @Test
    void numeroComExpoenteNoLimiteDeIntNoValorDeReembolsoNaoDerrubaACentral() throws Exception {
        String bruno = pessoaNova("bruno");
        String corpo = """
                {"jsonrpc":"2.0","id":1,"method":"tools/call",
                 "params":{"name":"reembolsar_pedido","arguments":{"pedido":120,"valor":1.0e2147483647,"motivo":"x","id":"id-1"}}}""";

        MockHttpServletResponse resposta = mcp(gerente(bruno), corpo);

        assertThat(resposta.getStatus()).as(resposta.getContentAsString()).isIn(200, 400);
        assertThat(resposta.getContentAsString()).contains("negado");
    }

    @Test
    void pessoaBloqueadaTambemNaoDerrubaACentralComExpoenteNoLimiteDeInt() throws Exception {
        String bruno = pessoaNova("bruno");
        bloqueia("pessoa", bruno);
        String corpo = """
                {"jsonrpc":"2.0","id":1,"method":"tools/call",
                 "params":{"name":"consultar_pedido","arguments":{"pedido":1e2147483647}}}""";

        MockHttpServletResponse resposta = mcp(gerente(bruno), corpo);

        assertThat(resposta.getStatus()).as(resposta.getContentAsString()).isIn(200, 400);
        assertThat(resposta.getContentAsString()).contains("bloqueado");
    }

    /** O mesmo número fora dos campos: o id da mensagem volta na resposta. */
    @Test
    void numeroComExpoenteNoLimiteDeIntNoIdDaMensagemNaoDerrubaACentral() throws Exception {
        String corpo = """
                {"jsonrpc":"2.0","id":1e2147483647,"method":"tools/call","params":{"name":"consultar_pedido","arguments":{"pedido":120}}}""";

        MockHttpServletResponse resposta = mcp(gerente(pessoaNova("bruno")), corpo);

        assertThat(resposta.getStatus()).as(resposta.getContentAsString()).isIn(200, 400);
        assertThat(resposta.getContentAsString()).hasSizeLessThan(1000);
    }
}
