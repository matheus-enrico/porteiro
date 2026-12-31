package com.exemplo.app.controller.dto;

import tools.jackson.databind.JsonNode;

/** {@code partida} é o número da versão que a pessoa via, e {@code regras}, o conteúdo inteiro, com os nomes do arquivo. */
public record PedidoDeProposta(Long partida, JsonNode regras, String motivo) {
}
