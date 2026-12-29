package com.exemplo.app.controller.dto;

import com.exemplo.app.model.Linha;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** {@code resultadoDesconhecido}: foi permitido há mais de 1 minuto e ninguém sabe se aconteceu. */
public record LinhaDoHistorico(long id, UUID chamada, UUID solicitacao, Instant quando, String pessoa, String nome, String equipe, String ia,
        String ferramenta, Map<String, String> parametros, String evento, String motivo, String versaoRegras, int quantidade,
        boolean resultadoDesconhecido) {

    public static LinhaDoHistorico de(Linha l) {
        return new LinhaDoHistorico(l.id(), l.chamadaId(), l.solicitacaoId(), l.quando(), l.pessoa(), l.nome() == null ? l.pessoa() : l.nome(),
                l.equipe(), l.ia(), l.ferramenta(), l.parametros(), l.evento(), l.motivo(), l.versaoRegras(), l.quantidade(), l.semResultado());
    }
}
