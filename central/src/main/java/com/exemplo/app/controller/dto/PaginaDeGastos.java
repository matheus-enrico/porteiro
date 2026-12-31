package com.exemplo.app.controller.dto;

import com.exemplo.app.model.GastoDoDia;
import java.time.LocalDate;
import java.util.List;

/** A tela de gastos. {@code teto} é por pessoa e por dia, e {@code hoje} soma todo mundo. */
public record PaginaDeGastos(List<Linha> linhas, boolean mais, int teto, Hoje hoje, String fuso) {

    /** {@code estimado}: alguma chamada ainda conta pela reserva, e não pelo gasto real. */
    public record Linha(LocalDate dia, String pessoa, String nome, String equipe, int chamadas, long tokens, boolean estimado) {

        public static Linha de(GastoDoDia g) {
            return new Linha(g.dia(), g.pessoa(), g.nome(), g.equipe(), g.chamadas(), g.tokens(), g.estimado());
        }
    }

    public record Hoje(long tokens, int pessoas) {
    }
}
