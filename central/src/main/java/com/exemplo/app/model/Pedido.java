package com.exemplo.app.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/** A compra na loja, como a sala-pedidos a mostrou agora. */
public record Pedido(long numero, String situacao, LocalDate data, BigDecimal valor) {
}
