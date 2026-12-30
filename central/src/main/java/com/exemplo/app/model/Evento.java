package com.exemplo.app.model;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/** As etapas que o histórico guarda. */
public enum Evento {
    PERMITIDO, NEGADO, AGUARDANDO, APROVADO, VENCIDO, CANCELADO, CONCLUIDO, FALHOU, BLOQUEADO, DESBLOQUEADO;

    public String nome() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<Evento> de(String nome) {
        return Arrays.stream(values()).filter(e -> e.nome().equals(nome)).findFirst();
    }
}
