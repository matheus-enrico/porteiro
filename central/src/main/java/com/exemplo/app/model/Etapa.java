package com.exemplo.app.model;

import java.util.Map;
import java.util.UUID;

/**
 * O que vai virar uma linha do histórico: de que chamada é, o que aconteceu e por quê. {@code pagamentoId} liga a decisão ao resultado
 * dela, porque a mesma solicitação pode ter mais de um pagamento.
 */
public record Etapa(UUID chamadaId, UUID solicitacaoId, UUID pagamentoId, Quem quem, String ferramenta, Map<String, String> parametros, Evento evento,
        String motivo) {
}
