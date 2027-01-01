package com.exemplo.app.controller.dto;

import com.exemplo.app.model.Linha;
import com.exemplo.app.model.Mudanca;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** {@code resultadoDesconhecido}: foi permitido há mais de 1 minuto e ninguém sabe se aconteceu. {@code mudancas} é vazia fora dos eventos das regras. */
public record LinhaDoHistorico(long id, UUID chamada, UUID solicitacao, Instant quando, String pessoa, String nome, String equipe, String ia,
        String ferramenta, Map<String, String> parametros, String evento, String motivo, String versaoRegras, int quantidade,
        boolean resultadoDesconhecido, List<Mudanca> mudancas) {

    public static LinhaDoHistorico de(Linha l) {
        return new LinhaDoHistorico(l.id(), l.chamadaId(), l.solicitacaoId(), l.quando(), l.pessoa(), l.nome() == null ? l.pessoa() : l.nome(),
                l.equipe(), l.ia(), l.ferramenta(), l.parametros(), l.evento(), l.motivo(), l.versaoRegras(), l.quantidade(), l.semResultado(),
                l.mudancas());
    }
}
