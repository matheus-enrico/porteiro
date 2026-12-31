package com.exemplo.app.model;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Uma mudança das regras que espera, ou esperou, a aprovação de outra pessoa. {@code partida} é a versão que se via ao propor. */
public record Proposta(UUID id, long partida, String conteudo, List<Mudanca> mudancas, String motivo, String pessoa, String nome, String equipe,
        String situacao, Instant criadaEm) {

    public static final String AGUARDANDO = "aguardando";
    public static final String APROVADA = "aprovada";
    public static final String NEGADA = "negada";
    public static final String CANCELADA = "cancelada";
}
