package com.exemplo.app.controller.dto;

import java.util.List;

public record PaginaDeVersoes(List<VersaoDaTela> versoes, boolean mais, String fuso) {
}
