package com.exemplo.app.controller.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import java.util.UUID;

/** Dinheiro vem como texto, sempre com duas casas: ninguém arredonda no caminho. */
public record PedidoDePagamento(@NotNull UUID id, @NotNull @Positive Long pedido, @NotNull @Pattern(regexp = DINHEIRO) String valor,
        @JsonProperty("valor_do_pedido") @NotNull @Pattern(regexp = DINHEIRO) String valorDoPedido) {

    private static final String DINHEIRO = "(?!0+\\.00)\\d{1,10}\\.\\d{2}";
}
