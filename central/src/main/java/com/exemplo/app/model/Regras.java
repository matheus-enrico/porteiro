package com.exemplo.app.model;

import java.math.BigDecimal;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/** O que a empresa permite, já conferido. {@code versao} é o resumo do conteúdo e vai em cada linha do histórico. */
public record Regras(String versao, ZoneId fuso, int prazoDaSolicitacaoMinutos, int chamadasPorMinuto,
        BigDecimal reembolsoDiretoPorDia, int tokensPorPessoaPorDia, Map<String, List<String>> telas,
        List<String> aprovadoresDasRegras, Map<String, Equipe> equipes) {

    public record Equipe(Consulta consultarPedido, Reembolso reembolsarPedido, Consulta verSolicitacao) {

        public List<String> ias(Ferramenta ferramenta) {
            return switch (ferramenta) {
                case CONSULTAR_PEDIDO -> consultarPedido == null ? List.of() : consultarPedido.ias();
                case REEMBOLSAR_PEDIDO -> reembolsarPedido == null ? List.of() : reembolsarPedido.ias();
                case VER_SOLICITACAO -> verSolicitacao == null ? List.of() : verSolicitacao.ias();
            };
        }
    }

    public record Consulta(List<String> ias) {
    }

    public record Reembolso(List<String> ias, BigDecimal valorDireto, BigDecimal valorComAprovacao, String aprovadores) {
    }

    public Regras comVersao(String outra) {
        return new Regras(outra, fuso, prazoDaSolicitacaoMinutos, chamadasPorMinuto, reembolsoDiretoPorDia, tokensPorPessoaPorDia, telas,
                aprovadoresDasRegras, equipes);
    }

    /** Por que esta pessoa, com esta IA, não pode usar a ferramenta. Vazio quer dizer que pode. */
    public Optional<String> recusa(Quem quem, Ferramenta ferramenta) {
        if (quem.equipe().isEmpty()) {
            return Optional.of(semEquipe(quem));
        }
        String nome = quem.equipe().get();
        Equipe equipe = equipes.get(nome);
        if (equipe == null) {
            return Optional.of("a equipe " + nome + " não está nas regras");
        }
        List<String> ias = equipe.ias(ferramenta);
        if (ias.isEmpty()) {
            return Optional.of("a equipe " + nome + " não pode " + ferramenta.verbo());
        }
        return ias.contains(quem.ia()) ? Optional.empty()
                : Optional.of("a equipe " + nome + " não pode " + ferramenta.verbo() + " com a IA " + quem.ia());
    }

    /** As regras de reembolso da equipe. Vazio quer dizer que ela não pode reembolsar. */
    public Optional<Reembolso> reembolsoDe(String equipe) {
        return Optional.ofNullable(equipes.get(equipe)).map(Equipe::reembolsarPedido);
    }

    /** As telas do painel que a equipe da pessoa abre. */
    public List<String> telasDe(Quem quem) {
        return quem.equipe()
                .map(e -> telas.entrySet().stream().filter(t -> t.getValue().contains(e)).map(Map.Entry::getKey).sorted().toList())
                .orElse(List.of());
    }

    /** Todas as IAs que alguma equipe pode usar. */
    public List<String> ias() {
        return equipes.values().stream().flatMap(e -> Stream.of(Ferramenta.values()).flatMap(f -> e.ias(f).stream())).distinct().sorted().toList();
    }

    public static String semEquipe(Quem quem) {
        return quem.equipes().isEmpty() ? "você não está em nenhuma equipe" : "você está em mais de uma equipe, e só pode estar em uma";
    }
}
