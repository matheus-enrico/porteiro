package com.exemplo.app.model;

import java.math.BigDecimal;
import java.util.UUID;

/** A ordem da central. Quem criou o id foi ela. */
public record Pagamento(UUID id, long pedido, BigDecimal valor, BigDecimal valorDoPedido) {
}
