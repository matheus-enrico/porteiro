package com.exemplo.app.model;

/** O pedido é válido, mas não cabe na situação de agora. A mensagem diz por quê. */
public class Conflito extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public Conflito(String mensagem) {
        super(mensagem);
    }
}
