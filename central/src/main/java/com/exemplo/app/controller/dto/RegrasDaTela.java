package com.exemplo.app.controller.dto;

import com.exemplo.app.model.Mudanca;
import com.exemplo.app.model.Proposta;
import com.fasterxml.jackson.annotation.JsonRawValue;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * As regras que valem ({@code regras}, com os nomes do arquivo e dinheiro como texto), quem as mudou, e a proposta aberta, se houver.
 * {@code soPeloArquivo} são os campos que uma proposta tem de trazer iguais.
 */
public record RegrasDaTela(VersaoDaTela versao, @JsonRawValue String regras, List<String> soPeloArquivo, Aberta proposta, Pode pode, String fuso) {

    /** {@code motivo} é o texto de quem propôs, não conferido. O que muda foi calculado pela central. */
    public record Aberta(UUID id, String pessoa, String nome, String equipe, String motivo, List<Mudanca> mudancas, Instant criadaEm) {

        public static Aberta de(Proposta p) {
            return new Aberta(p.id(), p.pessoa(), p.nome(), p.equipe(), p.motivo(), p.mudancas(), p.criadaEm());
        }
    }

    /** O que quem perguntou pode fazer agora. */
    public record Pode(boolean propor, boolean aprovar, boolean negar, boolean retirar) {
    }
}
