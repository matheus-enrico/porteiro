package com.exemplo.app.service;

import com.exemplo.app.model.Regras;
import com.exemplo.app.service.LeitorDeRegras.Escritas;
import com.exemplo.app.service.LeitorDeRegras.Telas;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

/** O que as regras têm de respeitar para valer. Devolve-as arrumadas sempre do mesmo jeito: listas em ordem, sem repetição. */
final class ConferenciaDasRegras {

    private static final int PRAZO_MAXIMO = 10_080;
    private static final int FREQUENCIA_MAXIMA = 10_000;
    private static final int TOKENS_MAXIMOS = 1_000_000_000;
    private static final int EQUIPES_MAXIMAS = 50;
    private static final int IAS_MAXIMAS = 20;

    private final ConferenciaDeValores valores;

    /** {@code onde} é de que arquivo vieram, para a mensagem. */
    ConferenciaDasRegras(String onde) {
        this.valores = new ConferenciaDeValores(onde);
    }

    Regras confere(Escritas lidas) {
        if (lidas == null) {
            throw valores.erro("equipes", "está vazio");
        }
        Map<String, Regras.Equipe> equipes = equipes(lidas.equipes());
        Map<String, List<String>> telas = telas(valores.presente("telas", lidas.telas()), equipes);
        equipes.forEach((nome, equipe) -> aprovadorAbreATela(nome, equipe, telas.get("aprovacoes")));
        Regras semResumo = new Regras("", valores.fuso(lidas.fuso()),
                valores.positivo("prazo_da_solicitacao_minutos", lidas.prazoDaSolicitacaoMinutos(), PRAZO_MAXIMO),
                valores.positivo("chamadas_por_minuto", lidas.chamadasPorMinuto(), FREQUENCIA_MAXIMA),
                valores.dinheiro("reembolso_direto_por_dia", lidas.reembolsoDiretoPorDia()),
                valores.ate("gastos.tokens_por_pessoa_por_dia", valores.presente("gastos", lidas.gastos()).tokensPorPessoaPorDia(), TOKENS_MAXIMOS),
                telas, aprovadores(lidas.aprovadoresDasRegras(), telas.get("regras"), equipes), equipes);
        return semResumo.comVersao(ConteudoDasRegras.resumo(semResumo));
    }

    private Map<String, Regras.Equipe> equipes(Map<String, Regras.Equipe> lidas) {
        if (valores.presente("equipes", lidas).size() > EQUIPES_MAXIMAS) {
            throw valores.erro("equipes", "passa de " + EQUIPES_MAXIMAS);
        }
        lidas.keySet().forEach(nome -> valores.nome("equipes", nome));
        Map<String, Regras.Equipe> arrumadas = new TreeMap<>();
        lidas.forEach((nome, equipe) -> arrumadas.put(nome, equipe("equipes." + nome, equipe, lidas)));
        return arrumadas;
    }

    private Regras.Equipe equipe(String campo, Regras.Equipe equipe, Map<String, Regras.Equipe> equipes) {
        if (equipe == null) {
            throw valores.erro(campo, "está vazio. Equipe sem ação se escreve com {}");
        }
        return new Regras.Equipe(consulta(campo + ".consultar_pedido", equipe.consultarPedido()),
                equipe.reembolsarPedido() == null ? null : reembolso(campo + ".reembolsar_pedido.", equipe.reembolsarPedido(), equipes),
                consulta(campo + ".ver_solicitacao", equipe.verSolicitacao()));
    }

    private Regras.Consulta consulta(String campo, Regras.Consulta consulta) {
        return consulta == null ? null : new Regras.Consulta(ias(campo + ".ias", consulta.ias()));
    }

    private Regras.Reembolso reembolso(String campo, Regras.Reembolso reembolso, Map<String, Regras.Equipe> equipes) {
        List<String> ias = ias(campo + "ias", reembolso.ias());
        BigDecimal direto = valores.dinheiro(campo + "valor_direto", reembolso.valorDireto());
        BigDecimal comAprovacao = valores.dinheiro(campo + "valor_com_aprovacao", reembolso.valorComAprovacao());
        if (direto.compareTo(comAprovacao) > 0) {
            throw valores.erro(campo + "valor_direto", "é maior que valor_com_aprovacao");
        }
        existe(campo + "aprovadores", valores.presente(campo + "aprovadores", reembolso.aprovadores()), equipes);
        return new Regras.Reembolso(ias, direto, comAprovacao, reembolso.aprovadores());
    }

    private Map<String, List<String>> telas(Telas telas, Map<String, Regras.Equipe> equipes) {
        Map<String, List<String>> todas = new TreeMap<>();
        todas.put("aprovacoes", daTela("telas.aprovacoes", telas.aprovacoes(), equipes));
        todas.put("historico", daTela("telas.historico", telas.historico(), equipes));
        todas.put("bloqueios", daTela("telas.bloqueios", telas.bloqueios(), equipes));
        todas.put("assistente", daTela("telas.assistente", telas.assistente(), equipes));
        todas.put("gastos", daTela("telas.gastos", telas.gastos(), equipes));
        todas.put("regras", naoVazia("telas.regras", daTela("telas.regras", telas.regras(), equipes)));
        return todas;
    }

    private List<String> daTela(String campo, List<String> quais, Map<String, Regras.Equipe> equipes) {
        valores.presente(campo, quais).forEach(equipe -> existe(campo, equipe, equipes));
        return emOrdem(quais);
    }

    /** Sem isto, ninguém resolveria as solicitações da equipe. */
    private void aprovadorAbreATela(String nome, Regras.Equipe equipe, List<String> abrem) {
        if (equipe.reembolsarPedido() != null && !abrem.contains(equipe.reembolsarPedido().aprovadores())) {
            throw valores.erro("telas.aprovacoes", "falta a equipe " + equipe.reembolsarPedido().aprovadores() + ", que aprova os reembolsos de " + nome);
        }
    }

    private List<String> aprovadores(List<String> quais, List<String> abrem, Map<String, Regras.Equipe> equipes) {
        String campo = "aprovadores_das_regras";
        List<String> todos = naoVazia(campo, daTela(campo, quais, equipes));
        todos.stream().filter(e -> !abrem.contains(e)).findFirst().ifPresent(e -> {
            throw valores.erro(campo, "a equipe " + e + " não abre a tela de regras");
        });
        return todos;
    }

    private List<String> ias(String campo, List<String> nomes) {
        naoVazia(campo, valores.presente(campo, nomes)).forEach(n -> valores.nome(campo, n));
        List<String> todas = emOrdem(nomes);
        if (todas.size() > IAS_MAXIMAS) {
            throw valores.erro(campo, "passa de " + IAS_MAXIMAS);
        }
        return todas;
    }

    private static List<String> emOrdem(List<String> nomes) {
        return List.copyOf(new TreeSet<>(nomes));
    }

    private List<String> naoVazia(String campo, List<String> nomes) {
        if (nomes.isEmpty()) {
            throw valores.erro(campo, "precisa de pelo menos um nome");
        }
        return nomes;
    }

    private void existe(String campo, String equipe, Map<String, Regras.Equipe> equipes) {
        if (equipe == null || !equipes.containsKey(equipe)) {
            // Numa proposta, este nome vem de fora e pode ter qualquer tamanho.
            throw valores.erro(campo, "a equipe " + Texto.curto(String.valueOf(equipe), ConferenciaDeValores.LETRAS_MAXIMAS) + " não existe em equipes");
        }
    }
}
