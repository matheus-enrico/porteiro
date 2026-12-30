package com.exemplo.app.controller.dto;

import java.time.Instant;
import java.util.List;

/** {@code agora} é o relógio da central: a tela conta o tempo por ele, e não pelo do computador da pessoa. */
public record PaginaDeSolicitacoes(List<SolicitacaoDaTela> solicitacoes, boolean mais, int aguardando, String total, Instant agora, String fuso) {
}
