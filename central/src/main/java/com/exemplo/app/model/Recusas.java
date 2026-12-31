package com.exemplo.app.model;

import java.time.Instant;

/** Recusas iguais, da mesma origem e no mesmo minuto. {@code pessoa} e {@code ia} são nulas quando o crachá não valia. */
public record Recusas(Instant minuto, String motivo, String origem, String pessoa, String ia, int quantidade) {
}
