package com.exemplo.app.controller.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/** O que a entrada precisa saber de politicas.yaml. */
public record Limites(@JsonProperty("chamadas_por_minuto") int chamadasPorMinuto) {
}
