package com.exemplo.app.model;

import java.time.Duration;

/** Até quando a resposta tem de sair. Cada passo gasta do mesmo prazo: vários passos lentos não somam mais do que ele. */
public record Prazo(long fim) {

    public static Prazo de(Duration quanto) {
        return new Prazo(System.nanoTime() + quanto.toNanos());
    }

    public Duration resta() {
        return Duration.ofNanos(Math.max(0, fim - System.nanoTime()));
    }

    /** O que resta, sem passar de {@code maximo}. */
    public Duration ate(Duration maximo) {
        Duration resta = resta();
        return resta.compareTo(maximo) < 0 ? resta : maximo;
    }
}
