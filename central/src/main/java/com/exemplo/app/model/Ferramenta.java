package com.exemplo.app.model;

import java.util.Arrays;
import java.util.Optional;

public enum Ferramenta {
    CONSULTAR_PEDIDO("consultar_pedido", "consultar"),
    REEMBOLSAR_PEDIDO("reembolsar_pedido", "reembolsar"),
    VER_SOLICITACAO("ver_solicitacao", "ver solicitações");

    private final String nome;
    private final String verbo;

    Ferramenta(String nome, String verbo) {
        this.nome = nome;
        this.verbo = verbo;
    }

    public String nome() {
        return nome;
    }

    public String verbo() {
        return verbo;
    }

    public static Optional<Ferramenta> de(String nome) {
        return Arrays.stream(values()).filter(f -> f.nome.equals(nome)).findFirst();
    }
}
