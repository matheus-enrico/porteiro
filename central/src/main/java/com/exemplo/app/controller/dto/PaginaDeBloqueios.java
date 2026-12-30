package com.exemplo.app.controller.dto;

import java.time.Instant;
import java.util.List;

/** Só os que valem agora. {@code quantos} conta todos, e não só os desta página. */
public record PaginaDeBloqueios(List<BloqueioDaTela> bloqueios, boolean mais, int quantos, Instant agora, String fuso) {
}
