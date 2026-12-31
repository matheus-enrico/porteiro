package com.exemplo.app.model;

import java.time.LocalDate;

/** O que uma pessoa gastou num dia. {@code semAcerto} é em quantas chamadas ainda vale a reserva, e não o gasto real. */
public record GastoDoDia(LocalDate dia, String pessoa, String nome, String equipe, long tokens, int chamadas, int semAcerto) {

    public boolean estimado() {
        return semAcerto > 0;
    }
}
