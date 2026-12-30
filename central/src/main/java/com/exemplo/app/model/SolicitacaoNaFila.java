package com.exemplo.app.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Uma solicitação como a tela de aprovações a mostra, com o que vem do pedido e os nomes das pessoas. Vencida já sai como vencida. */
public record SolicitacaoNaFila(UUID id, long pedido, BigDecimal valorDoPedido, BigDecimal valor, String textoDaIa, String porque, String pessoa,
        String nome, String ia, String situacao, Instant criadaEm, Instant venceEm, Instant encerradaEm, String resolvidaPor,
        String nomeDeQuemResolveu) {
}
