package com.exemplo.app.model;

/** O que uma chamada ao modelo gastou, como ele contou. O {@code total} inclui o raciocínio, e é ele que conta no teto. */
public record Uso(int entrada, int saida, int total) {
}
