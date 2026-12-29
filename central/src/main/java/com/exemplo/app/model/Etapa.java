package com.exemplo.app.model;

import java.util.Map;
import java.util.UUID;

/** O que vai virar uma linha do histórico: de que chamada é, o que aconteceu e por quê. */
public record Etapa(UUID chamadaId, UUID solicitacaoId, Quem quem, String ferramenta, Map<String, String> parametros, Evento evento,
        String motivo) {
}
