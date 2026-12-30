package com.exemplo.app.model;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/** O que se pode bloquear. */
public enum TipoDeBloqueio {
    PESSOA("Pessoa", "da pessoa"), IA("IA", "da IA"), FERRAMENTA("Ferramenta", "da ferramenta");

    private final String titulo;
    private final String dela;

    TipoDeBloqueio(String titulo, String dela) {
        this.titulo = titulo;
        this.dela = dela;
    }

    /** Como está no banco e na rota. */
    public String nome() {
        return name().toLowerCase(Locale.ROOT);
    }

    public String titulo() {
        return titulo;
    }

    /** Para "o bloqueio da pessoa...". */
    public String dela() {
        return dela;
    }

    public static Optional<TipoDeBloqueio> de(String nome) {
        return Arrays.stream(values()).filter(t -> t.nome().equals(nome)).findFirst();
    }
}
