package com.exemplo.app.model;

import java.math.BigDecimal;

/** O que a IA pediu, já conferido. {@code idChamada} é o id único que ela criou. */
public record PedidoDeReembolso(long pedido, BigDecimal valor, String motivo, String idChamada) {

    public boolean mesmosDados(long outroPedido, BigDecimal outroValor) {
        return pedido == outroPedido && valor.compareTo(outroValor) == 0;
    }
}
