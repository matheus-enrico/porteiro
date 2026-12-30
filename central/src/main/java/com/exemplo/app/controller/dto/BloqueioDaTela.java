package com.exemplo.app.controller.dto;

import com.exemplo.app.model.Bloqueio;
import java.time.Instant;
import java.util.UUID;

/** {@code equipe} só existe para pessoas. */
public record BloqueioDaTela(UUID id, String tipo, String alvo, String nome, String equipe, String motivo, String quemBloqueou, Instant quando) {

    public static BloqueioDaTela de(Bloqueio b) {
        return new BloqueioDaTela(b.id(), b.tipo(), b.alvo(), b.nome(), b.equipe(), b.motivo(), b.quemBloqueou(), b.quando());
    }
}
