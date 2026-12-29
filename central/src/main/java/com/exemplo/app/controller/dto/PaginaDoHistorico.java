package com.exemplo.app.controller.dto;

import java.util.List;

/** {@code ias} e {@code ferramentas} são as opções dos filtros; {@code fuso}, a hora que a tela mostra: a mesma dos limites do dia. */
public record PaginaDoHistorico(List<LinhaDoHistorico> linhas, boolean maisNovas, boolean maisAntigas, List<String> ias, List<String> ferramentas,
        String fuso) {
}
