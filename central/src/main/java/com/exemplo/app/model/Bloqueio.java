package com.exemplo.app.model;

import java.time.Instant;
import java.util.UUID;

/** Um bloqueio que está valendo. {@code nome} e {@code equipe} são os da pessoa; para IA e ferramenta, o nome é o próprio alvo. */
public record Bloqueio(UUID id, String tipo, String alvo, String nome, String equipe, String motivo, String quemBloqueou, Instant quando) {
}
