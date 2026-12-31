package com.exemplo.app.model;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Uma linha do histórico, como está gravada. {@code nome} vem de quem já apareceu, e {@code semResultado} é calculado na leitura. */
public record Linha(Long id, UUID chamadaId, UUID solicitacaoId, Instant quando, String pessoa, String nome, String equipe, String ia,
        String ferramenta, Map<String, String> parametros, String evento, String motivo, String versaoRegras, int quantidade,
        boolean semResultado, List<Mudanca> mudancas) {
}
