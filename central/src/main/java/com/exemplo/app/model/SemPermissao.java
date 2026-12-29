package com.exemplo.app.model;

/** A pessoa entrou, mas não pode. {@code bloqueada} diz ao painel que a sessão tem de acabar. */
public class SemPermissao extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final boolean bloqueada;

    public SemPermissao(String mensagem, boolean bloqueada) {
        super(mensagem);
        this.bloqueada = bloqueada;
    }

    public boolean bloqueada() {
        return bloqueada;
    }
}
