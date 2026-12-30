package com.exemplo.app.model;

/** politicas.yaml não vale: a central não pode iniciar. A mensagem diz a linha ou o campo. */
public class RegrasInvalidas extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public RegrasInvalidas(String mensagem) {
        super(mensagem);
    }

    public RegrasInvalidas(String mensagem, Throwable causa) {
        super(mensagem, causa);
    }
}
