package com.exemplo.app.model;

import java.util.List;
import java.util.Optional;

/** Quem está pedindo, tirado só do crachá. {@code pessoa} é o login, que é único e não muda. */
public record Quem(String pessoa, String nome, List<String> equipes, String ia) {

    public Quem {
        equipes = List.copyOf(equipes);
    }

    /** Só quem está em exatamente uma equipe tem equipe. */
    public Optional<String> equipe() {
        return equipes.size() == 1 ? Optional.of(equipes.getFirst()) : Optional.empty();
    }
}
