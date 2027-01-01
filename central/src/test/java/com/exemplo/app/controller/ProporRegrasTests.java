package com.exemplo.app.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.exemplo.app.RegrasTeste;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/** SPEC 4.16, ver e propor. */
class ProporRegrasTests extends RegrasTeste {

    private static final Consumer<ObjectNode> PARA_300 = r -> reembolso(r).put("valor_direto", "300.00");

    private void recusada(String corpo, String campo, String problema) throws Exception {
        MockHttpServletResponse resposta = propoe(corpo, bruno, "gerencia");
        assertThat(resposta.getStatus()).as(resposta.getContentAsString()).isEqualTo(422);
        assertThat(le(resposta).path("campo").asString()).isEqualTo(campo);
        assertThat(le(resposta).path("problema").asString()).contains(problema);
        assertThat(regras().path("proposta").isNull()).isTrue();
    }

    @Test
    void mostraAsRegrasQuemAsMudouEOQueCadaUmPode() throws Exception {
        JsonNode agora = regras();
        assertThat(agora.at("/regras/equipes/gerencia/reembolsar_pedido/valor_direto").asString()).isEqualTo("200.00");
        assertThat(agora.at("/regras/gastos/tokens_por_pessoa_por_dia").asInt()).isEqualTo(100_000);
        assertThat(agora.at("/versao/origem").asString()).isEqualTo("arquivo");
        assertThat(agora.at("/versao/desde").asString()).isNotBlank();
        assertThat(agora.path("fuso").asString()).isEqualTo("Europe/Lisbon");
        assertThat(agora.path("soPeloArquivo")).extracting(JsonNode::asString).containsExactly("fuso", "telas.regras", "aprovadores_das_regras");
        assertThat(agora.path("pode").toString()).isEqualTo("{\"propor\":true,\"aprovar\":false,\"negar\":false,\"retirar\":false}");

        String id = proposto(PARA_300);
        JsonNode deElisa = regras();
        assertThat(deElisa.at("/proposta/id").asString()).isEqualTo(id);
        assertThat(deElisa.at("/proposta/nome").asString()).isEqualTo(bruno + " Teste");
        assertThat(deElisa.at("/proposta/motivo").asString()).isEqualTo("Natal chegou");
        assertThat(deElisa.at("/proposta/mudancas").toString()).isEqualTo("[{\"campo\":\"equipes.gerencia.reembolsar_pedido.valor_direto\","
                + "\"de\":\"200.00\",\"para\":\"300.00\",\"sentido\":\"libera mais\"}]");
        assertThat(deElisa.path("pode").toString()).isEqualTo("{\"propor\":false,\"aprovar\":true,\"negar\":true,\"retirar\":false}");
        assertThat(le(painel("/api/regras", bruno, "gerencia")).path("pode").toString()).isEqualTo("{\"propor\":false,\"aprovar\":false,\"negar\":false,\"retirar\":true}");
        assertThat(le(painel("/api/regras", "rita", "gerencia")).path("pode").toString()).isEqualTo("{\"propor\":false,\"aprovar\":false,\"negar\":false,\"retirar\":false}");
        assertThat(limiteDireto()).as("enquanto espera, valem as de antes").isEqualTo("200.00");
    }

    @Test
    void quemNaoTemATelaNaoVeNemPropoe() throws Exception {
        String corpo = proposta(PARA_300);
        for (String equipe : List.of("suporte", "auditoria")) {
            assertThat(painel("/api/regras", "ana", equipe).getStatus()).isEqualTo(403);
            assertThat(painel("/api/regras/versoes", "ana", equipe).getStatus()).isEqualTo(403);
            MockHttpServletResponse resposta = propoe(corpo, "ana", equipe);
            assertThat(resposta.getStatus()).isEqualTo(403);
            assertThat(le(resposta).path("motivo").asString()).isEqualTo("sem_permissao");
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
        "/chamadas_por_minuto             | 0              | chamadas_por_minuto | maior que zero",
        "/chamadas_por_minuto             | 60.5           | chamadas_por_minuto | valor ou formato errado",
        "/chamadas_por_minuto             | 1e999999999    | chamadas_por_minuto | valor ou formato errado",
        "/chamadas_por_minuto             | null           | chamadas_por_minuto | falta este campo",
        "/reembolso_direto_por_dia        | 1e999999999    | reembolso_direto_por_dia | ``",
        "/reembolso_direto_por_dia        | \"1e999999999\" | reembolso_direto_por_dia | passa de 1.000.000,00 €",
        "/reembolso_direto_por_dia        | \"0.001\"      | reembolso_direto_por_dia | mais de duas casas",
        "/equipes/gerencia/reembolsar_pedido/valor_direto | \"1000.01\" | equipes.gerencia.reembolsar_pedido.valor_direto | é maior que valor_com_aprovacao",
        "/equipes/gerencia/reembolsar_pedido/aprovadores | \"chefia\" | equipes.gerencia.reembolsar_pedido.aprovadores | não existe",
        "/equipes/gerencia/reembolsar_pedido/aprovadores | \"seguranca\" | telas.aprovacoes | falta a equipe seguranca",
        "/equipes/gerencia/consultar_pedido/ias | [\"a\\nb\"] | equipes.gerencia.consultar_pedido.ias | quebra de linha",
        "/equipes/estoque                 | {\"voar\":{}}  | equipes.estoque.voar | campo desconhecido",
        "/telas/regras                    | [\"gerencia\",\"direcao\",\"seguranca\",\"suporte\"] | telas.regras | só muda pelo arquivo",
        "/telas/regras                    | null           | telas.regras | falta este campo",
        "/aprovadores_das_regras          | [\"direcao\"]  | aprovadores_das_regras | só muda pelo arquivo",
        "/fuso                            | \"America/Sao_Paulo\" | fuso | só muda pelo arquivo"})
    void oErroDizOCampoComAsExigenciasDoArquivo(String onde, String valor, String campo, String problema) throws Exception {
        int corte = onde.lastIndexOf('/');
        // Texto, e não número pronto: 1e999999999 tem de chegar à central como foi escrito.
        String corpo = proposta(r -> ((ObjectNode) (corte == 0 ? r : r.at(onde.substring(0, corte)))).put(onde.substring(corte + 1), "AQUI")).replace("\"AQUI\"", valor);
        recusada(corpo, campo, problema);
    }

    @Test
    void naoSeApagaEquipeQueUmCampoFixoCitaNemSePropoeNadaNemSemMotivo() throws Exception {
        recusada(proposta(r -> ((ObjectNode) r.path("equipes")).remove("gerencia")), "telas.assistente", "a equipe gerencia não existe");
        recusada(proposta(r -> {
            ((ObjectNode) r.path("equipes")).remove("seguranca");
            ((ObjectNode) r.path("telas")).putArray("bloqueios");
        }), "telas.regras", "a equipe seguranca não existe");
        recusada(proposta(r -> { }), "regras", "não muda nada");
        recusada(proposta(r -> reembolso(r).put("valor_direto", 2e2)), "regras", "não muda nada");
        recusada(proposta(PARA_300).replace("Natal chegou", "  "), "motivo", "escreva o motivo");
        recusada(proposta(PARA_300).replace("Natal chegou", "x".repeat(301)), "motivo", "passa de 300 letras");
        recusada(proposta(PARA_300).replace("\"partida\"", "\"outra\""), "partida", "falta este campo");
        recusada("{\"partida\":" + regras().at("/versao/numero").asLong() + ",\"motivo\":\"x\"}", "equipes", "está vazio");
    }

    /** Quem propõe não escolhe o que o histórico e quem aprova leem: um "mudancas" mandado junto é ignorado ou recusado. */
    @Test
    void aListaDoQueMudaESempreDaCentral() throws Exception {
        String corpo = proposta(PARA_300).replaceFirst("\\{", "{\"mudancas\":[{\"campo\":\"fuso\"}],");
        MockHttpServletResponse resposta = propoe(corpo, bruno, "gerencia");
        if (resposta.getStatus() == 201) {
            assertThat(le(resposta).path("mudancas").toString()).contains("valor_direto").doesNotContain("fuso");
        } else {
            assertThat(resposta.getStatus()).isBetween(400, 422);
        }
    }

    @Test
    void duasPropostasNoMesmoInstanteSoUmaEntra() throws Exception {
        String corpo = proposta(PARA_300);
        for (int i = 0; i < 5; i++) {
            List<String> pessoas = IntStream.range(0, 8).mapToObj(n -> pessoaNova("rita")).toList();
            List<MockHttpServletResponse> respostas = juntas(pessoas.stream()
                    .map(p -> (java.util.concurrent.Callable<MockHttpServletResponse>) () -> propoe(corpo, p, "gerencia")).toList());
            assertThat(respostas).filteredOn(r -> r.getStatus() == 201).hasSize(1);
            String autor = regras().at("/proposta/nome").asString();
            for (MockHttpServletResponse r : respostas) {
                if (r.getStatus() != 201) {
                    assertThat(r.getStatus()).isEqualTo(409);
                    assertThat(le(r).path("motivo").asString()).isEqualTo("ja_ha_proposta");
                    assertThat(le(r).path("autor").asString()).isEqualTo(autor);
                    assertThat(le(r).path("detail").asString()).contains(autor, "esperar");
                }
            }
            assertThat(resolve(regras().at("/proposta/id").asString(), "negar", "elisa", "direcao").getStatus()).isEqualTo(200);
        }
    }

    @Test
    void seAsRegrasMudaramDepoisDeAbrirATelaAPropostaERecusada() throws Exception {
        String antiga = proposta(r -> r.put("prazo_da_solicitacao_minutos", 45));
        muda(PARA_300);
        MockHttpServletResponse resposta = propoe(antiga, bruno, "gerencia");
        assertThat(resposta.getStatus()).isEqualTo(409);
        assertThat(le(resposta).path("motivo").asString()).isEqualTo("regras_mudaram");
        assertThat(limiteDireto()).isEqualTo("300.00");
        assertThat(propoe(proposta(r -> r.put("prazo_da_solicitacao_minutos", 45)), bruno, "gerencia").getStatus()).isEqualTo(201);
    }

    @Test
    void quemProposRetiraEPropoeOutra() throws Exception {
        String id = proposto(PARA_300);
        assertThat(resolve(id, "retirar", "elisa", "direcao").getStatus()).as("só a própria").isEqualTo(403);
        assertThat(situacaoDa(id)).isEqualTo("aguardando");
        assertThat(resolve(id, "retirar", bruno, "gerencia").getStatus()).isEqualTo(200);
        assertThat(situacaoDa(id)).isEqualTo("cancelada");
        assertThat(caminhoDa(id)).extracting(l -> l.path("evento").asString()).containsExactly("regras_propostas", "regras_canceladas");
        assertThat(caminhoDa(id).get(1).path("motivo").asString()).isEqualTo("Retirada por quem propôs");
        MockHttpServletResponse tarde = resolve(id, "aprovar", "elisa", "direcao");
        assertThat(tarde.getStatus()).isEqualTo(409);
        assertThat(le(tarde).path("motivo").asString()).isEqualTo("ja_resolvida");
        assertThat(le(tarde).path("situacao").asString()).isEqualTo("cancelada");
        proposto(PARA_300);
    }

    @ParameterizedTest
    @ValueSource(strings = {"aprovar", "negar", "retirar"})
    void propostaQueNaoExisteEIdErrado(String acao) throws Exception {
        assertThat(resolve(UUID.randomUUID().toString(), acao, "elisa", "direcao").getStatus()).isEqualTo(404);
        assertThat(resolve("abc", acao, "elisa", "direcao").getStatus()).isEqualTo(400);
        assertThat(resolve(UUID.randomUUID().toString(), acao, "ana", "suporte").getStatus()).isEqualTo(403);
    }

    @Test
    void soProporAceitaAte256KB() throws Exception {
        String grande = proposta(PARA_300).replace("\"partida\"", " ".repeat(200 * 1024) + "\"partida\"");
        assertThat(propoe(grande, bruno, "gerencia").getStatus()).isEqualTo(201);
        assertThat(propoe(grande.replace(" \"partida\"", " ".repeat(60 * 1024) + "\"partida\""), bruno, "gerencia").getStatus()).isEqualTo(413);
        assertThat(envia("/api/regras/propostas/" + UUID.randomUUID() + "/negar", "{\"motivo\":\"" + "x".repeat(65 * 1024) + "\"}", "elisa", "direcao").getStatus()).isEqualTo(413);
    }

    @Test
    void cinquentaEquipesAbremEmMenosDeUmSegundo() throws Exception {
        muda(r -> {
            ObjectNode equipes = (ObjectNode) r.path("equipes");
            for (int i = equipes.size(); i < 50; i++) {
                ArrayNode ias = equipes.putObject("equipe" + i).putObject("consultar_pedido").putArray("ias");
                IntStream.range(0, 20).forEach(n -> ias.add("ia-" + n));
            }
        });
        long antes = System.nanoTime();
        assertThat(regras().at("/regras/equipes").size()).isEqualTo(50);
        assertThat(painel("/api/regras/versoes", "elisa", "direcao").getStatus()).isEqualTo(200);
        assertThat((System.nanoTime() - antes) / 1_000_000).isLessThan(1000);
    }
}
