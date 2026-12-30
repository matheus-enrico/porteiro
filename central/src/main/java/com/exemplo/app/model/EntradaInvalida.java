package com.exemplo.app.model;

/** O que veio na chamada não serve. A mensagem diz o campo e o que corrigir. */
public class EntradaInvalida extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public EntradaInvalida(String mensagem) {
        super(mensagem);
    }

    public EntradaInvalida(String mensagem, Throwable causa) {
        super(mensagem, causa);
    }
}
