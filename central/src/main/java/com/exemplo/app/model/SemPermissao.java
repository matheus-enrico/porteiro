package com.exemplo.app.model;

/** A pessoa entrou, mas não pode. O motivo diz ao painel se a sessão tem de acabar. */
public class SemPermissao extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final MotivoDaRecusa motivo;

    public SemPermissao(String mensagem, MotivoDaRecusa motivo) {
        super(mensagem);
        this.motivo = motivo;
    }

    public MotivoDaRecusa motivo() {
        return motivo;
    }
}
