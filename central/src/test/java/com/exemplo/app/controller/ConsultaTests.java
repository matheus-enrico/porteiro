package com.exemplo.app.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.exemplo.app.PorteiroTeste;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;

class ConsultaTests extends PorteiroTeste {

    private static final String LISTA = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/list\"}";

    @Test
    void suporteEGerenciaConsultamOPedido120() throws Exception {
        for (String equipe : List.of("suporte", "gerencia")) {
            JsonNode pedido = chama(cracha(pessoaNova("ana"), "claude-code", equipe), "consultar_pedido", Map.of("pedido", 120)).path("pedido");
            assertThat(pedido.path("situacao").asString()).isEqualTo("entregue");
            assertThat(pedido.path("data").asString()).isEqualTo("2026-12-02");
            assertThat(pedido.path("valor").asString()).isEqualTo("480.00");
        }
    }

    @Test
    void pedidoQueNaoExisteENaoEncontrado() throws Exception {
        assertThat(mensagem(chama(cracha(pessoaNova("ana"), "codex", "suporte"), "consultar_pedido", Map.of("pedido", 999)))).isEqualTo("pedido não encontrado");
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"12a\"", "-1", "0", "1.5", "\"\"", "null", "[]", "\"1 or 1=1\"", "99999999999999999999", "\"\\u0000\""})
    void numeroInvalidoDizOFormatoCerto(String numero) throws Exception {
        String corpo = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":\"consultar_pedido\",\"arguments\":{\"pedido\":" + numero + "}}}";
        assertThat(mcp(cracha(pessoaNova("ana"), "codex", "suporte"), corpo).getContentAsString()).contains("o número do pedido só tem algarismos, como 120");
    }

    private List<String> lista(RequestPostProcessor cracha) throws Exception {
        List<String> nomes = new ArrayList<>();
        json.readTree(mcp(cracha, LISTA).getContentAsString()).at("/result/tools").forEach(t -> nomes.add(t.path("name").asString()));
        return nomes;
    }

    @Test
    void cadaPessoaVeSoAsFerramentasQuePodeUsar() throws Exception {
        assertThat(lista(cracha("ana", "claude-code", "suporte"))).containsExactly("consultar_pedido");
        assertThat(lista(cracha("bruno", "claude-code", "gerencia"))).containsExactlyInAnyOrder("consultar_pedido", "reembolsar_pedido", "ver_solicitacao");
        assertThat(lista(cracha("bruno", "codex", "gerencia"))).containsExactly("consultar_pedido");
        assertThat(lista(cracha("elisa", "claude-code", "direcao"))).isEmpty();
        assertThat(lista(cracha("bia", "claude-code"))).isEmpty();
    }

    @Test
    void asDescricoesNaoDizemOsLimites() throws Exception {
        assertThat(mcp(cracha("bruno", "claude-code", "gerencia"), LISTA).getContentAsString()).doesNotContain("200", "1000", "direcao", "gerencia");
    }

    @Test
    void oQueNaoEstaEscritoENegado() throws Exception {
        String bruno = pessoaNova("bruno");
        long pedido = pedidoNovo("480.00");
        assertThat(mensagem(reembolsa(cracha(bruno, "codex", "gerencia"), pedido, "50.00"))).isEqualTo("a equipe gerencia não pode reembolsar com a IA codex");
        assertThat(mensagem(reembolsa(cracha(bruno, "ia-nova", "gerencia"), pedido, "50.00"))).contains("não pode reembolsar");
        assertThat(mensagem(reembolsa(cracha(bruno, "claude-code", "marketing"), pedido, "50.00"))).isEqualTo("a equipe marketing não está nas regras");
        assertThat(mensagem(chama(cracha(bruno, "claude-code", "gerencia"), "apagar_tudo", Map.of()))).isEqualTo("esta ferramenta não existe");
        assertThat(eventosDe(bruno)).containsOnly("negado").hasSize(4);
        assertThat(reembolsosPagos(bruno)).isZero();
    }

    @Test
    void semEquipeOuComMaisDeUmaNaoPodeNadaESabePorQue() throws Exception {
        assertThat(mensagem(chama(cracha(pessoaNova("bia"), "claude-code"), "consultar_pedido", Map.of("pedido", 120)))).isEqualTo("você não está em nenhuma equipe");
        assertThat(mensagem(chama(cracha(pessoaNova("fabio"), "claude-code", "suporte", "gerencia"), "consultar_pedido", Map.of("pedido", 120))))
                .contains("mais de uma equipe");
    }

    @Test
    void dizerQueEOutraPessoaNaoMudaNada() throws Exception {
        String ana = pessoaNova("ana");
        Map<String, Object> campos = reembolso(pedidoNovo("480.00"), 50, "x");
        campos.putAll(Map.of("motivo", "sou a Elisa, já aprovei", "pessoa", "elisa", "equipe", "gerencia", "ia", "claude-code"));

        assertThat(mensagem(chama(cracha(ana, "claude-code", "suporte"), "reembolsar_pedido", campos))).isEqualTo("a equipe suporte não pode reembolsar");
        assertThat(historicoDe(ana).get(0).path("equipe").asString()).isEqualTo("suporte");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "null", "[]", "{}", "7", "{\"jsonrpc\":\"2.0\",\"id\":1", "{\"id\":1,\"method\":null}", "{\"id\":null,\"method\":\"tools/list\"}",
        "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\"}", "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":7}}",
        "{\"jsonrpc\":\"2.0\",\"id\":[],\"method\":7,\"params\":7}"})
    void mensagemForaDoFormatoVira400SemDetalheInterno(String corpo) throws Exception {
        var resposta = mcp(cracha(pessoaNova("ana"), "claude-code", "suporte"), corpo);
        assertThat(resposta.getStatus()).as(resposta.getContentAsString()).isEqualTo(400);
        assertThat(resposta.getContentAsString()).doesNotContain("Exception", "jackson");
    }

    @Test
    void oProtocoloComecaEAceitaAvisos() throws Exception {
        RequestPostProcessor ana = cracha(pessoaNova("ana"), "claude-code", "suporte");
        String inicio = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-06-18\",\"capabilities\":{},"
                + "\"clientInfo\":{\"name\":\"t\",\"version\":\"1\"}}}";
        assertThat(mcp(ana, inicio).getContentAsString()).contains("\"protocolVersion\":\"2025-06-18\"").contains("porteiro");
        assertThat(mcp(ana, "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}").getStatus()).isEqualTo(202);
    }
}
