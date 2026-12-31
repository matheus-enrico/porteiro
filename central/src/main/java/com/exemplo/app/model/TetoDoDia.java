package com.exemplo.app.model;

import java.time.OffsetDateTime;

/** A reserva não coube no que a pessoa ainda pode gastar hoje. {@code voltaEm} é a próxima meia-noite do fuso das regras. */
public class TetoDoDia extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final OffsetDateTime voltaEm;

    public TetoDoDia(OffsetDateTime voltaEm) {
        super("O limite de tokens de hoje acabou.");
        this.voltaEm = voltaEm;
    }

    public OffsetDateTime voltaEm() {
        return voltaEm;
    }
}
