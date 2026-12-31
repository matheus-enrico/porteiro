package com.exemplo.app.controller.dto;

import com.exemplo.app.model.EntradaInvalida;
import com.exemplo.app.model.Recusas;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** O que a entrada recusou, somado por minuto. {@code id} é do envio: repetido, não soma de novo. */
public record EnvioDeRecusas(UUID id, List<Somada> recusas) {

    private static final int TEXTO_MAXIMO = 300;

    /** {@code pessoa} e {@code ia} vêm juntas, e só quando o crachá valia. */
    public record Somada(Instant minuto, String motivo, String origem, String pessoa, String ia, int quantidade) {

        Recusas confere() {
            if (minuto == null || quantidade < 1 || !texto(motivo) || !texto(origem)) {
                throw new EntradaInvalida("cada recusa precisa de minuto, motivo, origem e quantidade");
            }
            if (!juntas()) {
                throw new EntradaInvalida("pessoa e ia vêm juntas");
            }
            return new Recusas(minuto, motivo, origem, pessoa, ia, quantidade);
        }

        private boolean juntas() {
            return pessoa == null && ia == null || texto(pessoa) && texto(ia);
        }

        private static boolean texto(String texto) {
            return texto != null && !texto.isBlank() && texto.length() <= TEXTO_MAXIMO;
        }
    }

    public List<Recusas> confere() {
        if (id == null || recusas == null || recusas.contains(null)) {
            throw new EntradaInvalida("faltam o id e as recusas do envio");
        }
        return recusas.stream().map(Somada::confere).toList();
    }
}
