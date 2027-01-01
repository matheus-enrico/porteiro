package com.exemplo.app.service;

import com.exemplo.app.model.Mudanca;
import com.exemplo.app.model.Regras;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/** Compara duas regras campo a campo. É o que quem aprova lê: por isso quem faz a lista é a central, e nunca quem propõe. */
final class MudancasDasRegras {

    private static final Regras.Equipe SEM_ACAO = new Regras.Equipe(null, null, null);
    private static final Regras.Reembolso SEM_REEMBOLSO = new Regras.Reembolso(List.of(), null, null, null);

    private final List<Mudanca> mudancas = new ArrayList<>();

    private MudancasDasRegras() {
    }

    /** Vazia só quando as duas são iguais. */
    static List<Mudanca> entre(Regras antes, Regras depois) {
        MudancasDasRegras m = new MudancasDasRegras();
        m.troca("fuso", antes.fuso().getId(), depois.fuso().getId());
        m.inteiro("prazo_da_solicitacao_minutos", antes.prazoDaSolicitacaoMinutos(), depois.prazoDaSolicitacaoMinutos());
        m.inteiro("chamadas_por_minuto", antes.chamadasPorMinuto(), depois.chamadasPorMinuto());
        m.dinheiro("reembolso_direto_por_dia", antes.reembolsoDiretoPorDia(), depois.reembolsoDiretoPorDia());
        m.inteiro("gastos.tokens_por_pessoa_por_dia", antes.tokensPorPessoaPorDia(), depois.tokensPorPessoaPorDia());
        depois.telas().forEach((tela, equipes) -> m.nomes("telas." + tela, antes.telas().getOrDefault(tela, List.of()), equipes));
        m.troca("aprovadores_das_regras", String.join(", ", antes.aprovadoresDasRegras()), String.join(", ", depois.aprovadoresDasRegras()));
        m.equipes(antes.equipes(), depois.equipes());
        return List.copyOf(m.mudancas);
    }

    private void equipes(Map<String, Regras.Equipe> antes, Map<String, Regras.Equipe> depois) {
        Set<String> todas = new TreeSet<>(antes.keySet());
        todas.addAll(depois.keySet());
        for (String nome : todas) {
            String campo = "equipes." + nome;
            if (!antes.containsKey(nome)) {
                inclui(campo, null, "criada", Mudanca.MUDA);
            }
            if (!depois.containsKey(nome)) {
                inclui(campo, "existia", null, Mudanca.MUDA);
            }
            equipe(campo, antes.getOrDefault(nome, SEM_ACAO), depois.getOrDefault(nome, SEM_ACAO));
        }
    }

    private void equipe(String campo, Regras.Equipe antes, Regras.Equipe depois) {
        consulta(campo + ".consultar_pedido", antes.consultarPedido(), depois.consultarPedido());
        reembolso(campo + ".reembolsar_pedido", antes.reembolsarPedido(), depois.reembolsarPedido());
        consulta(campo + ".ver_solicitacao", antes.verSolicitacao(), depois.verSolicitacao());
    }

    private void consulta(String campo, Regras.Consulta antes, Regras.Consulta depois) {
        acao(campo, antes, depois);
        nomes(campo + ".ias", antes == null ? List.of() : antes.ias(), depois == null ? List.of() : depois.ias());
    }

    private void reembolso(String campo, Regras.Reembolso antes, Regras.Reembolso depois) {
        acao(campo, antes, depois);
        Regras.Reembolso de = antes == null ? SEM_REEMBOLSO : antes;
        Regras.Reembolso para = depois == null ? SEM_REEMBOLSO : depois;
        nomes(campo + ".ias", de.ias(), para.ias());
        dinheiro(campo + ".valor_direto", de.valorDireto(), para.valorDireto());
        dinheiro(campo + ".valor_com_aprovacao", de.valorComAprovacao(), para.valorComAprovacao());
        troca(campo + ".aprovadores", de.aprovadores(), para.aprovadores());
    }

    private void acao(String campo, Object antes, Object depois) {
        if (antes == null && depois != null) {
            inclui(campo, null, "permitido", Mudanca.LIBERA);
        } else if (antes != null && depois == null) {
            inclui(campo, "permitido", null, Mudanca.RESTRINGE);
        }
    }

    /** Uma mudança para cada nome que entra ou sai: numa linha só, tirar um e pôr outro não teria sentido certo. */
    private void nomes(String campo, List<String> antes, List<String> depois) {
        depois.stream().filter(n -> !antes.contains(n)).forEach(n -> inclui(campo, null, n, Mudanca.LIBERA));
        antes.stream().filter(n -> !depois.contains(n)).forEach(n -> inclui(campo, n, null, Mudanca.RESTRINGE));
    }

    private void inteiro(String campo, int antes, int depois) {
        if (antes != depois) {
            inclui(campo, String.valueOf(antes), String.valueOf(depois), depois > antes ? Mudanca.LIBERA : Mudanca.RESTRINGE);
        }
    }

    /** Nulo é a ação que não existia, ou deixou de existir. Os valores vêm sempre com duas casas. */
    private void dinheiro(String campo, BigDecimal antes, BigDecimal depois) {
        BigDecimal de = antes == null ? BigDecimal.ONE.negate() : antes;
        BigDecimal para = depois == null ? BigDecimal.ONE.negate() : depois;
        if (de.compareTo(para) != 0) {
            inclui(campo, texto(antes), texto(depois), para.compareTo(de) > 0 ? Mudanca.LIBERA : Mudanca.RESTRINGE);
        }
    }

    private static String texto(BigDecimal valor) {
        return valor == null ? null : valor.toPlainString();
    }

    private void troca(String campo, String antes, String depois) {
        if (!Objects.equals(antes, depois)) {
            inclui(campo, antes, depois, Mudanca.MUDA);
        }
    }

    private void inclui(String campo, String de, String para, String sentido) {
        mudancas.add(new Mudanca(campo, de, para, sentido));
    }
}
