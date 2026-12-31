package com.exemplo.app.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.exemplo.app.model.Mudanca;
import com.exemplo.app.model.Regras;
import com.exemplo.app.model.RegrasInvalidas;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

class MudancasDasRegrasTests {

    private static final JsonMapper JSON = JsonMapper.shared();
    private static final Regras LOJA = LeitorDeRegras.le(Path.of("politicas.yaml"));
    private static final String TEXTO = ConteudoDasRegras.escreve(LOJA);

    private static List<Mudanca> trocando(String de, String para) {
        assertThat(TEXTO).contains(de);
        return MudancasDasRegras.entre(LOJA, LeitorDeRegras.le(TEXTO.replace(de, para)));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "-", quoteCharacter = '`', value = {
        "\"valor_direto\":\"200.00\"             | \"valor_direto\":\"300\"             | equipes.gerencia.reembolsar_pedido.valor_direto | 200.00 | 300.00 | libera mais",
        "\"valor_com_aprovacao\":\"1000.00\"     | \"valor_com_aprovacao\":500          | equipes.gerencia.reembolsar_pedido.valor_com_aprovacao | 1000.00 | 500.00 | restringe",
        "\"prazo_da_solicitacao_minutos\":30     | \"prazo_da_solicitacao_minutos\":20  | prazo_da_solicitacao_minutos | 30 | 20 | restringe",
        "\"chamadas_por_minuto\":60              | \"chamadas_por_minuto\":61           | chamadas_por_minuto | 60 | 61 | libera mais",
        "\"reembolso_direto_por_dia\":\"1000.00\" | \"reembolso_direto_por_dia\":0      | reembolso_direto_por_dia | 1000.00 | 0.00 | restringe",
        "\"tokens_por_pessoa_por_dia\":100000    | \"tokens_por_pessoa_por_dia\":5      | gastos.tokens_por_pessoa_por_dia | 100000 | 5 | restringe",
        "\"historico\":[\"auditoria\"]           | \"historico\":[]                     | telas.historico | auditoria | - | restringe",
        "\"bloqueios\":[\"seguranca\"]           | \"bloqueios\":[\"seguranca\",\"direcao\"] | telas.bloqueios | - | direcao | libera mais",
        "\"fuso\":\"Europe/Lisbon\"              | \"fuso\":\"Europe/Madrid\"           | fuso | Europe/Lisbon | Europe/Madrid | muda",
        "\"aprovadores_das_regras\":[\"direcao\",\"seguranca\"] | \"aprovadores_das_regras\":[\"direcao\"] | aprovadores_das_regras | direcao, seguranca | direcao | muda",
        "\"auditoria\":{}                        | \"auditoria\":{},\"estoque\":{}      | equipes.estoque | - | criada | muda"})
    void cadaCampoDizOAntesODepoisEOSentido(String de, String para, String campo, String antes, String depois, String sentido) {
        assertThat(trocando(de, para)).containsExactly(new Mudanca(campo, antes, depois, sentido));
    }

    @Test
    void tirarUmaAcaoRestringeTudoOQueElaTinha() {
        List<Mudanca> mudancas = MudancasDasRegras.entre(LOJA, LeitorDeRegras.le(TEXTO.replaceFirst("\"reembolsar_pedido\":\\{[^}]*},", "")));
        assertThat(mudancas).contains(new Mudanca("equipes.gerencia.reembolsar_pedido", "permitido", null, "restringe"),
                new Mudanca("equipes.gerencia.reembolsar_pedido.valor_direto", "200.00", null, "restringe"),
                new Mudanca("equipes.gerencia.reembolsar_pedido.ias", "claude-code", null, "restringe"));
        assertThat(mudancas).noneMatch(m -> "libera mais".equals(m.sentido()));
        assertThat(MudancasDasRegras.entre(LeitorDeRegras.le(TEXTO.replaceFirst("\"reembolsar_pedido\":\\{[^}]*},", "")), LOJA))
                .contains(new Mudanca("equipes.gerencia.reembolsar_pedido", null, "permitido", "libera mais")).noneMatch(m -> "restringe".equals(m.sentido()));
    }

    /** O que quem aprova não vê não pode mudar: lista vazia só com conteúdo igual, e o que se guarda se lê de volta igual. */
    @Test
    void nenhumaDiferencaEscapaDaLista() {
        long semente = System.nanoTime();
        Random sorte = new Random(semente);
        int validas = 0;
        for (int i = 0; i < 3000; i++) {
            ObjectNode mexidas = (ObjectNode) JSON.readTree(TEXTO);
            for (int j = sorte.nextInt(4); j >= 0; j--) {
                mexe(mexidas, sorte);
            }
            Regras novas;
            try {
                novas = LeitorDeRegras.le(mexidas.toString());
            } catch (RegrasInvalidas e) {
                continue;
            }
            validas++;
            String escritas = ConteudoDasRegras.escreve(novas);
            List<Mudanca> mudancas = MudancasDasRegras.entre(LOJA, novas);
            assertThat(mudancas.isEmpty()).as("semente %s: %s", semente, escritas).isEqualTo(escritas.equals(TEXTO));
            assertThat(LeitorDeRegras.le(escritas)).as("semente %s", semente).isEqualTo(novas);
            assertThat(novas.versao().equals(LOJA.versao())).as("semente %s", semente).isEqualTo(escritas.equals(TEXTO));
        }
        assertThat(validas).isGreaterThan(300);
    }

    /** Desce por um caminho ao acaso e troca, tira ou põe alguma coisa. */
    private static void mexe(ObjectNode raiz, Random sorte) {
        JsonNode lugar = raiz;
        while (true) {
            if (lugar instanceof ArrayNode lista) {
                if (!lista.isEmpty() && sorte.nextBoolean()) {
                    lista.remove(sorte.nextInt(lista.size()));
                } else {
                    lista.add(List.of("direcao", "auditoria", "suporte", "codex", "nova-ia").get(sorte.nextInt(5)));
                }
                return;
            }
            ObjectNode objeto = (ObjectNode) lugar;
            List<String> nomes = new ArrayList<>(objeto.propertyNames());
            if (nomes.isEmpty()) {
                objeto.putObject("consultar_pedido").putArray("ias").add("codex");
                return;
            }
            String nome = nomes.get(sorte.nextInt(nomes.size()));
            JsonNode valor = objeto.get(nome);
            if (valor.isContainer() && sorte.nextInt(8) > 0) {
                lugar = valor;
            } else if (valor.isObject()) {
                objeto.remove(nome);
                return;
            } else if (!valor.isContainer()) {
                objeto.put(nome, Stream.of("10", "200", "1000.00", "direcao", "seguranca").toList().get(sorte.nextInt(5)));
                return;
            }
        }
    }
}
