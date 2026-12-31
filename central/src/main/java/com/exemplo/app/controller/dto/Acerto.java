package com.exemplo.app.controller.dto;

import com.exemplo.app.model.EntradaInvalida;
import com.exemplo.app.model.Uso;
import com.fasterxml.jackson.annotation.JsonProperty;

/** O gasto que o modelo informou. Tudo zero quando a reserva volta. */
public record Acerto(@JsonProperty("tokens_entrada") Integer entrada, @JsonProperty("tokens_saida") Integer saida, Integer total) {

    private static final int TOKENS_MAXIMOS = 1_000_000;

    public Uso confere() {
        return new Uso(numero("tokens_entrada", entrada), numero("tokens_saida", saida), numero("total", total));
    }

    private static int numero(String campo, Integer valor) {
        if (valor == null || valor < 0 || valor > TOKENS_MAXIMOS) {
            throw new EntradaInvalida(campo + " vai de 0 a " + TOKENS_MAXIMOS);
        }
        return valor;
    }
}
