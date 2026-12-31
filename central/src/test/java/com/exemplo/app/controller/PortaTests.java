package com.exemplo.app.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.exemplo.app.PorteiroTeste;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.JsonNode;

/** O que vale para qualquer pedido: endereço, método e tamanho. A frequência é da entrada. E o que cada pessoa abre no painel. */
class PortaTests extends PorteiroTeste {

    @Test
    void enderecoQueNaoExisteEMetodoErrado() throws Exception {
        assertThat(mvc.perform(get("/nao-existe")).andReturn().getResponse().getStatus()).isEqualTo(404);
        assertThat(painel("/api/nao-existe", "carla", "auditoria").getStatus()).isEqualTo(404);
        assertThat(mvc.perform(get("/mcp").header("X-Prova", ENTRADA.prova()).with(gerente("bruno"))).andReturn().getResponse().getStatus()).isEqualTo(405);
        assertThat(mvc.perform(post("/api/historico").with(cracha("carla", "painel", "auditoria"))).andReturn().getResponse().getStatus()).isEqualTo(405);
    }

    @Test
    void corpoAcimaDe64KbERecusadoAntesDoCracha() throws Exception {
        assertThat(mvc.perform(post("/mcp").content(new byte[64 * 1024 + 1])).andReturn().getResponse().getStatus()).isEqualTo(413);
        assertThat(mvc.perform(porMcp().content(new byte[64 * 1024])).andReturn().getResponse().getStatus()).isEqualTo(401);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "tools/call | {\"name\":\"consultar_pedido\",\"arguments\":\"texto\"}",
        "tools/call | {\"name\":\"consultar_pedido\",\"arguments\":[1]}",
        "tools/call | {\"name\":\"consultar_pedido\",\"arguments\":{\"pedido\":120},\"_meta\":\"texto\"}",
        "tools/call | [\"consultar_pedido\"]",
        "tools/call | \"consultar_pedido\"",
        "initialize | \"texto\"",
        "initialize | {\"protocolVersion\":{},\"capabilities\":7,\"clientInfo\":\"x\"}",
        "initialize | {}",
        "initialize | null",
        "tools/list | \"texto\"",
        "tools/list | {\"cursor\":{},\"_meta\":3}",
        "ping | 3"})
    void parametroForaDoFormatoNuncaViraErroDoServidor(String metodo, String parametros) throws Exception {
        String corpo = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"%s\",\"params\":%s}".formatted(metodo, parametros);

        MockHttpServletResponse resposta = mcp(cracha(pessoaNova("ana"), "codex", "suporte"), corpo);

        assertThat(resposta.getStatus()).as(resposta.getContentAsString()).isIn(200, 400);
        assertThat(resposta.getContentAsString()).doesNotContain("Exception", "jackson", "io.model", "com.exemplo");
    }

    @Test
    void cadaEquipeTemASuaTela() throws Exception {
        assertThat(telas("elisa", "direcao")).isEqualTo("[\"aprovacoes\",\"regras\"]");
        assertThat(telas("carla", "auditoria")).isEqualTo("[\"gastos\",\"historico\"]");
        assertThat(telas("diego", "seguranca")).isEqualTo("[\"bloqueios\",\"regras\"]");
        assertThat(telas("ana", "suporte")).isEqualTo("[\"assistente\"]");
        JsonNode bia = json.readTree(painel("/api/eu", "bia").getContentAsString());
        assertThat(bia.path("aviso").asString()).isEqualTo("você não está em nenhuma equipe");
        assertThat(bia.path("telas").isEmpty()).isTrue();
        assertThat(json.readTree(painel("/api/eu", "fabio", "auditoria", "direcao").getContentAsString()).path("telas").isEmpty()).isTrue();
    }

    private String telas(String pessoa, String equipe) throws Exception {
        return json.readTree(painel("/api/eu", pessoa, equipe).getContentAsString()).path("telas").toString();
    }
}
