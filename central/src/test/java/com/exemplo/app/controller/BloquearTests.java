package com.exemplo.app.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.exemplo.app.PorteiroTeste;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.JsonNode;

/** Diego bloqueia e desbloqueia pela rota do painel. O que um bloqueio já gravado impede está em BloqueioTests. */
class BloquearTests extends PorteiroTeste {

    private MockHttpServletResponse pede(String tipo, String alvo, String motivo) throws Exception {
        return envia("/api/bloqueios", json.writeValueAsString(Map.of("tipo", tipo, "alvo", alvo, "motivo", motivo)), "diego", "seguranca");
    }

    private String bloqueio(String tipo, String alvo) throws Exception {
        return corpo(pede(tipo, alvo, "Computador perdido"), 200).path("id").asString();
    }

    private MockHttpServletResponse solta(String id, String motivo) throws Exception {
        return envia("/api/bloqueios/" + id + "/desbloquear", json.writeValueAsString(Map.of("motivo", motivo)), "diego", "seguranca");
    }

    private JsonNode corpo(MockHttpServletResponse resposta, int codigo) throws Exception {
        assertThat(resposta.getStatus()).as(resposta.getContentAsString()).isEqualTo(codigo);
        return json.readTree(resposta.getContentAsString());
    }

    private JsonNode naLista(String id) throws Exception {
        for (int pagina = 1;; pagina++) {
            JsonNode lida = corpo(painel("/api/bloqueios?pagina=" + pagina, "diego", "seguranca"), 200);
            for (JsonNode b : lida.path("bloqueios")) {
                if (id.equals(b.path("id").asString())) {
                    return b;
                }
            }
            if (!lida.path("mais").asBoolean()) {
                return null;
            }
        }
    }

    private List<String> eventosDoCaminho(long linha) throws Exception {
        List<String> eventos = new ArrayList<>();
        corpo(painel("/api/historico/" + linha, "carla", "auditoria"), 200).forEach(l -> eventos.add(l.path("evento").asString()));
        return eventos;
    }

    @Test
    void bloquearUmaPessoaValeNaChamadaSeguinteENoPainel() throws Exception {
        String bruno = gerenteConhecido();
        long pedido = pedidoNovo("480.00");
        assertThat(resultado(reembolsa(gerente(bruno), pedido, "10.00"))).isEqualTo("concluído");

        String id = bloqueio("pessoa", bruno);

        assertThat(mensagem(reembolsa(gerente(bruno), pedido, "10.00"))).isEqualTo("você está bloqueado pela segurança");
        assertThat(corpo(painel("/api/eu", bruno, "gerencia"), 403).path("motivo").asString()).isEqualTo("pessoa_bloqueada");
        // O que já foi concluído não é desfeito.
        assertThat(reembolsosPagos(bruno)).isEqualTo(1);
        JsonNode b = naLista(id);
        assertThat(b.path("tipo").asString()).isEqualTo("pessoa");
        assertThat(b.path("alvo").asString()).isEqualTo(bruno);
        assertThat(b.path("nome").asString()).isEqualTo(bruno + " Teste");
        assertThat(b.path("equipe").asString()).isEqualTo("gerencia");
        assertThat(b.path("motivo").asString()).isEqualTo("Computador perdido");
        assertThat(b.path("quemBloqueou").asString()).isEqualTo("diego Teste");
        assertThat(b.path("quando").asString()).isNotBlank();
    }

    @Test
    void bloquearCancelaAsAbertasEDesbloquearNaoAsTraz() throws Exception {
        String bruno = gerenteConhecido();
        String marta = gerenteConhecido();
        long pedido = pedidoNovo("480.00");
        String dele = solicitacaoNova(bruno, pedido, "300.00");
        String dela = solicitacaoNova(marta, pedidoNovo("480.00"), "300.00");
        String vencida = solicitacaoNova(bruno, pedidoNovo("480.00"), "300.00");
        vence(vencida);

        String id = bloqueio("pessoa", bruno);

        // Elisa estava com a tela aberta desde antes.
        JsonNode recusa = corpo(aprova(dele), 409);
        assertThat(recusa.path("situacao").asString()).isEqualTo("cancelada");
        assertThat(recusa.path("detail").asString()).isEqualTo("Esta solicitação já foi cancelada. Nada foi pago.");
        assertThat(corpo(aprova(vencida), 409).path("situacao").asString()).isEqualTo("vencida");
        assertThat(situacaoVistaPor(gerente(marta), dela)).isEqualTo("aguardando");
        assertThat(reembolsosPagos(bruno)).isZero();

        corpo(solta(id, "Computador achado"), 200);
        assertThat(situacaoVistaPor(gerente(bruno), dele)).isEqualTo("cancelada");
        assertThat(corpo(aprova(dele), 409).path("situacao").asString()).isEqualTo("cancelada");
        // A cancelada saiu da soma do pedido: 200 € voltam a ser diretos.
        assertThat(resultado(reembolsa(gerente(bruno), pedido, "200.00"))).isEqualTo("concluído");
        long linha = banco().sql("select id from historico where solicitacao_id = :s::uuid and evento = 'aguardando'").param("s", dele).query(Long.class).single();
        assertThat(eventosDoCaminho(linha)).containsExactly("aguardando", "cancelado");
    }

    @Test
    void bloquearAIaOuAFerramentaCancelaSoAsDela() throws Exception {
        String bruno = gerenteConhecido();
        String dele = solicitacaoNova(bruno, pedidoNovo("480.00"), "300.00");
        String codex = bloqueio("ia", "codex");
        String consulta = bloqueio("ferramenta", "consultar_pedido");
        try {
            assertThat(situacaoVistaPor(gerente(bruno), dele)).isEqualTo("aguardando");
        } finally {
            solta(codex, "Revisto");
            solta(consulta, "Revisto");
        }
        for (String[] alvo : new String[][] {{"ia", "claude-code"}, {"ferramenta", "reembolsar_pedido"}}) {
            String aberta = solicitacaoNova(bruno, pedidoNovo("480.00"), "300.00");
            solta(bloqueio(alvo[0], alvo[1]), "Revisto");
            assertThat(situacaoVistaPor(gerente(bruno), aberta)).as(alvo[1]).isEqualTo("cancelada");
        }
    }

    /** Carla nunca usou uma IA nem decidiu nada: só abriu a tela dela. */
    @Test
    void quemSoAbreOPainelTambemPodeSerBloqueado() throws Exception {
        String carla = pessoaNova("carla");
        painel("/api/eu", carla, "auditoria");

        assertThat(alvos("pessoa", carla)).containsExactly(carla + "|" + carla + " Teste|auditoria");
        bloqueio("pessoa", carla);
        assertThat(painel("/api/historico", carla, "auditoria").getStatus()).isEqualTo(403);
    }

    @Test
    void oHistoricoGuardaQuemBloqueouQuemSoltouEPorque() throws Exception {
        String bruno = gerenteConhecido();
        solta(bloqueio("pessoa", bruno), "Computador achado");

        List<String> linhas = banco().sql("select pessoa || '|' || equipe || '|' || ia || '|' || evento || '|' || motivo from historico "
                + "where parametros->>'alvo' = :b order by id").param("b", bruno).query(String.class).list();
        assertThat(linhas).containsExactly("diego|seguranca|painel|bloqueado|Pessoa " + bruno + ": Computador perdido",
                "diego|seguranca|painel|desbloqueado|Pessoa " + bruno + ": Computador achado");
        long linha = banco().sql("select max(id) from historico where parametros->>'alvo' = :b").param("b", bruno).query(Long.class).single();
        assertThat(eventosDoCaminho(linha)).containsExactly("bloqueado", "desbloqueado");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "pessoa     | ana-conhecida |              | escreva o motivo",
        "pessoa     | ana-conhecida | '   '        | escreva o motivo",
        "equipe     | suporte       | Um motivo    | pessoa, ia ou ferramenta",
        "pessoa     |               | Um motivo    | escolha quem ou o que bloquear",
        "pessoa     | nunca-apareceu | Um motivo   | ninguém com o login nunca-apareceu",
        "ia         | painel        | Um motivo    | a IA painel não está nas regras",
        "ferramenta | apagar_tudo   | Um motivo    | a ferramenta apagar_tudo não existe"})
    void dadoErradoERecusadoENadaEBloqueado(String tipo, String alvo, String motivo, String frase) throws Exception {
        chama(cracha("ana-conhecida", "codex", "suporte"), "consultar_pedido", Map.of("pedido", 120));
        long antes = bloqueiosGravados();

        assertThat(corpo(pede(tipo, alvo == null ? "" : alvo, motivo == null ? "" : motivo), 400).path("detail").asString()).contains(frase);
        assertThat(bloqueiosGravados()).isEqualTo(antes);
    }

    private long bloqueiosGravados() {
        return banco().sql("select count(*) from bloqueios").query(Long.class).single();
    }

    @Test
    void campoQueFaltaOuCompridoTambemERecusado() throws Exception {
        for (String corpo : new String[] {"{}", "{\"tipo\":\"pessoa\"}", "{\"tipo\":null,\"alvo\":null,\"motivo\":null}", "null", "", "{", "[]",
                "{\"tipo\":\"pessoa\",\"alvo\":\"a\\u0000b\",\"motivo\":\"x\"}", "{\"tipo\":\"ia\",\"alvo\":\"codex\",\"motivo\":\"" + "x".repeat(301) + "\"}"}) {
            assertThat(envia("/api/bloqueios", corpo, "diego", "seguranca").getStatus()).as(corpo).isEqualTo(400);
        }
        assertThat(envia("/api/bloqueios/nao-e-id/desbloquear", "{\"motivo\":\"x\"}", "diego", "seguranca").getStatus()).isEqualTo(400);
    }

    @Test
    void diegoNaoBloqueiaASiMesmoEATentativaFicaNoHistorico() throws Exception {
        String diego = pessoaNova("diego");
        painel("/api/eu", diego, "seguranca");
        String pedido = json.writeValueAsString(Map.of("tipo", "pessoa", "alvo", diego, "motivo", "Teste"));

        assertThat(corpo(envia("/api/bloqueios", pedido, diego, "seguranca"), 409).path("detail").asString()).isEqualTo("Você não pode bloquear a si mesmo.");
        assertThat(painel("/api/eu", diego, "seguranca").getStatus()).isEqualTo(200);
        assertThat(eventosDe(diego)).containsExactly("negado");
    }

    @Test
    void desbloquearExigeMotivoESoValeUmaVez() throws Exception {
        String bruno = gerenteConhecido();
        String id = bloqueio("pessoa", bruno);

        assertThat(corpo(solta(id, "  "), 400).path("detail").asString()).contains("escreva o motivo");
        assertThat(corpo(pede("pessoa", bruno, "De novo"), 409).path("detail").asString()).contains("já está bloquead");
        assertThat(resultado(reembolsa(gerente(bruno), pedidoNovo("480.00"), "10.00"))).isEqualTo("negado");
        corpo(solta(id, "Computador achado"), 200);
        assertThat(corpo(solta(id, "Outra vez"), 409).path("detail").asString()).contains("já não vale");
        assertThat(naLista(id)).isNull();
        assertThat(solta(UUID.randomUUID().toString(), "x").getStatus()).isEqualTo(404);
        assertThat(resultado(reembolsa(gerente(bruno), pedidoNovo("480.00"), "10.00"))).isEqualTo("concluído");
    }

    @Test
    void soASegurancaVeBloqueiaESolta() throws Exception {
        String bruno = gerenteConhecido();
        String id = bloqueio("pessoa", bruno);
        String certo = "{\"tipo\":\"ia\",\"alvo\":\"codex\",\"motivo\":\"x\"}";
        for (String equipe : List.of("suporte", "gerencia", "direcao", "auditoria")) {
            assertThat(painel("/api/bloqueios", "x", equipe).getStatus()).as(equipe).isEqualTo(403);
            assertThat(painel("/api/bloqueios/alvos?tipo=pessoa&comeca=b", "x", equipe).getStatus()).as(equipe).isEqualTo(403);
            // Nem com o dado errado: quem não pode fica sabendo só disso.
            for (String corpo : List.of(certo, "{\"tipo\":\"x\"}")) {
                assertThat(envia("/api/bloqueios", corpo, "x", equipe).getStatus()).as(equipe).isEqualTo(403);
            }
            assertThat(envia("/api/bloqueios/" + id + "/desbloquear", "{\"motivo\":\"\"}", "x", equipe).getStatus()).as(equipe).isEqualTo(403);
        }
        assertThat(naLista(id)).isNotNull();
        // Quem foi bloqueado não se solta, mesmo sendo da segurança.
        String diego = pessoaNova("diego");
        painel("/api/eu", diego, "seguranca");
        bloqueia("pessoa", diego);
        assertThat(envia("/api/bloqueios/" + id + "/desbloquear", "{\"motivo\":\"x\"}", diego, "seguranca").getStatus()).isEqualTo(403);
    }

    @Test
    void sugereAlvosDeCadaTipo() throws Exception {
        String zuleica = pessoaNova("zuleica");
        chama(cracha(zuleica, "codex", "suporte"), "consultar_pedido", Map.of("pedido", 120));

        assertThat(alvos("pessoa", zuleica)).containsExactly(zuleica + "|" + zuleica + " Teste|suporte");
        assertThat(alvos("ia", "claude")).containsExactly("claude-code|claude-code|");
        assertThat(alvos("ia", "Claude%20Code")).containsExactly("claude-code|claude-code|");
        assertThat(alvos("ferramenta", "ped")).containsExactly("consultar_pedido|consultar_pedido|", "reembolsar_pedido|reembolsar_pedido|");
        assertThat(alvos("ferramenta", "")).isEmpty();
        assertThat(alvos("pessoa", "%25")).isEmpty();
        assertThat(painel("/api/bloqueios/alvos?tipo=equipe&comeca=a", "diego", "seguranca").getStatus()).isEqualTo(400);
        assertThat(painel("/api/bloqueios/alvos?tipo=pessoa&comeca=%00", "diego", "seguranca").getStatus()).isEqualTo(400);
    }

    private List<String> alvos(String tipo, String comeca) throws Exception {
        List<String> achados = new ArrayList<>();
        corpo(painel("/api/bloqueios/alvos?tipo=" + tipo + "&comeca=" + comeca, "diego", "seguranca"), 200)
                .forEach(a -> achados.add(a.path("alvo").asString() + "|" + a.path("nome").asString() + "|" + (a.path("equipe").isNull() ? "" : a.path("equipe").asString())));
        return achados;
    }

    /** O bloqueio de verdade, com chamadas e aprovação chegando juntas: depois dele, nada aberto e nada novo pago. */
    @Test
    void bloqueioEChamadasNoMesmoInstanteNaoDeixamNadaAberto() throws Exception {
        for (int rodada = 0; rodada < 10; rodada++) {
            String bruno = gerenteConhecido();
            String aberta = solicitacaoNova(bruno, pedidoNovo("2400.00"), "300.00");
            long pedido = pedidoNovo("2400.00");
            List<Callable<Object>> tarefas = new ArrayList<>();
            tarefas.add(() -> aprova(aberta).getStatus());
            for (int i = 0; i < 6; i++) {
                String valor = i % 2 == 0 ? "10.00" : "300.00";
                tarefas.add(() -> resultado(reembolsa(gerente(bruno), pedido, valor)));
            }
            tarefas.add(3, () -> bloqueio("pessoa", bruno));
            List<Object> respostas = juntas(tarefas);

            assertThat(banco().sql("select count(*) from solicitacoes where pessoa = :b and situacao = 'aguardando'").param("b", bruno).query(Integer.class).single())
                    .as("%s", respostas).isZero();
            // No histórico, nada da pessoa é pago depois da linha do bloqueio.
            assertThat(banco().sql("select count(*) from historico h where h.pessoa = :b and h.evento in ('permitido', 'concluido', 'aguardando') "
                    + "and h.id > (select id from historico where evento = 'bloqueado' and parametros->>'alvo' = :b)").param("b", bruno).query(Integer.class).single())
                    .as("%s", respostas).isZero();
        }
    }

    @Test
    void doisBloqueiosJuntosViramUmSo() throws Exception {
        String bruno = gerenteConhecido();
        List<Integer> codigos = juntas(java.util.Collections.nCopies(5, () -> pede("pessoa", bruno, "Computador perdido").getStatus()));

        assertThat(codigos).filteredOn(c -> c == 200).hasSize(1);
        assertThat(codigos).filteredOn(c -> c == 409).hasSize(4);
    }
}
