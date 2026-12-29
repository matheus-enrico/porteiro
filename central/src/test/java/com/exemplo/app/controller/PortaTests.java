package com.exemplo.app.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.exemplo.app.PorteiroTeste;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;

/** O que vale para qualquer pedido: endereço, método, tamanho e frequência. E o que cada pessoa abre no painel. */
class PortaTests extends PorteiroTeste {

    @Test
    void enderecoQueNaoExisteEMetodoErrado() throws Exception {
        assertThat(mvc.perform(get("/nao-existe")).andReturn().getResponse().getStatus()).isEqualTo(404);
        assertThat(painel("/api/nao-existe", "carla", "auditoria").getStatus()).isEqualTo(404);
        assertThat(mvc.perform(get("/mcp").with(gerente("bruno"))).andReturn().getResponse().getStatus()).isEqualTo(405);
        assertThat(mvc.perform(post("/api/historico").with(cracha("carla", "painel", "auditoria"))).andReturn().getResponse().getStatus()).isEqualTo(405);
    }

    @Test
    void corpoAcimaDe64KbERecusadoAntesDoCracha() throws Exception {
        assertThat(mvc.perform(post("/mcp").content(new byte[64 * 1024 + 1])).andReturn().getResponse().getStatus()).isEqualTo(413);
        assertThat(mvc.perform(post("/mcp").content(new byte[64 * 1024])).andReturn().getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    void a61aChamadaDoMinutoEspera() throws Exception {
        String ana = pessoaNova("ana");
        RequestPostProcessor cracha = cracha(ana, "codex", "suporte");
        for (int i = 0; i < 60; i++) {
            assertThat(resultado(chama(cracha, "consultar_pedido", Map.of("pedido", 120)))).isEqualTo("concluído");
        }
        String corpo = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":\"consultar_pedido\",\"arguments\":{\"pedido\":120}}}";
        MockHttpServletResponse demais = mcp(cracha, corpo);

        assertThat(demais.getStatus()).isEqualTo(429);
        assertThat(Integer.parseInt(demais.getHeader("Retry-After"))).isBetween(1, 60);
        assertThat(historicoDe(ana).get(0).path("motivo").asString()).startsWith("Chamadas demais em um minuto");
        // O limite é de cada pessoa com cada IA.
        assertThat(mcp(cracha(ana, "claude-code", "suporte"), corpo).getStatus()).isEqualTo(200);
        assertThat(mcp(cracha(pessoaNova("ana"), "codex", "suporte"), corpo).getStatus()).isEqualTo(200);
    }

    @Test
    void cadaEquipeTemASuaTela() throws Exception {
        assertThat(telas("elisa", "direcao")).isEqualTo("[\"aprovacoes\"]");
        assertThat(telas("carla", "auditoria")).isEqualTo("[\"historico\"]");
        assertThat(telas("diego", "seguranca")).isEqualTo("[\"bloqueios\"]");
        assertThat(telas("ana", "suporte")).isEqualTo("[]");
        JsonNode bia = json.readTree(painel("/api/eu", "bia").getContentAsString());
        assertThat(bia.path("aviso").asString()).isEqualTo("você não está em nenhuma equipe");
        assertThat(bia.path("telas").isEmpty()).isTrue();
        assertThat(json.readTree(painel("/api/eu", "fabio", "auditoria", "direcao").getContentAsString()).path("telas").isEmpty()).isTrue();
    }

    private String telas(String pessoa, String equipe) throws Exception {
        return json.readTree(painel("/api/eu", pessoa, equipe).getContentAsString()).path("telas").toString();
    }
}
