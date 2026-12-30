package com.exemplo.app.model;

/** A sala parou, demorou ou respondeu o que não se entende: ninguém sabe o que ela fez. */
public class SalaSemResposta extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public SalaSemResposta(String mensagem) {
        super(mensagem);
    }

    public SalaSemResposta(String mensagem, Throwable causa) {
        super(mensagem, causa);
    }
}
