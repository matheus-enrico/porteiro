package com.exemplo.app.model;

import java.util.Locale;

/** O que a sala diz sobre um pagamento. Só {@code PAGO} mexeu em dinheiro. */
public enum Resultado {
    PAGO, ENCERRADO, OUTROS_DADOS, PASSA_DO_PEDIDO;

    public String nome() {
        return name().toLowerCase(Locale.ROOT);
    }
}
