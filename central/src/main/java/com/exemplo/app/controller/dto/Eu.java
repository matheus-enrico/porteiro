package com.exemplo.app.controller.dto;

import java.util.List;

/** {@code aviso} explica por que a pessoa entrou e não pode nada. Nulo quando ela tem equipe. */
public record Eu(String pessoa, String nome, String equipe, List<String> telas, String aviso) {
}
