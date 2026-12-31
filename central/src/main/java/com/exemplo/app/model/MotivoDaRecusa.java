package com.exemplo.app.model;

import java.util.Locale;

/** Por que um 403. O painel e a entrada leem este nome, e a frase é para a pessoa. Só a pessoa bloqueada perde a sessão. */
public enum MotivoDaRecusa {
    PESSOA_BLOQUEADA, IA_BLOQUEADA, FERRAMENTA_BLOQUEADA, SEM_PERMISSAO;

    public String nome() {
        return name().toLowerCase(Locale.ROOT);
    }
}
