package com.exemplo.app.controller.dto;

/** {@code tipo} é pessoa, ia ou ferramenta, e {@code alvo}, o login ou o nome dela. */
public record PedidoDeBloqueio(String tipo, String alvo, String motivo) {
}
