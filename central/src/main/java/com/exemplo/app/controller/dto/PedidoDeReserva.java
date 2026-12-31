package com.exemplo.app.controller.dto;

import com.exemplo.app.model.EntradaInvalida;
import java.util.UUID;
import java.util.regex.Pattern;

/** O que a entrada separa antes de perguntar ao modelo. O id é dela, para poder devolver a reserva cuja resposta se perdeu. */
public record PedidoDeReserva(UUID id, String modelo, Integer tokens) {

    private static final int TOKENS_MAXIMOS = 1_000_000;
    private static final Pattern MODELO = Pattern.compile("[A-Za-z0-9._:/-]{1,100}");

    public PedidoDeReserva confere() {
        if (id == null || modelo == null || !MODELO.matcher(modelo).matches()) {
            throw new EntradaInvalida("a reserva precisa de id e do nome do modelo");
        }
        if (tokens == null || tokens < 1 || tokens > TOKENS_MAXIMOS) {
            throw new EntradaInvalida("tokens vai de 1 a " + TOKENS_MAXIMOS);
        }
        return this;
    }
}
