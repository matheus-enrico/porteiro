package com.exemplo.app.controller.dto;

import java.time.OffsetDateTime;

/** O que a própria pessoa já gastou hoje, e quando a conta recomeça. */
public record GastoDeHoje(long tokens, int teto, boolean estimado, OffsetDateTime voltaEm) {
}
