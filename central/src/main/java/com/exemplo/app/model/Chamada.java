package com.exemplo.app.model;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Uma chamada em andamento: quem pediu, o quê, e o id que junta as linhas dela no histórico. */
public record Chamada(UUID id, Quem quem, String ferramenta, Map<String, String> parametros) {

    public Etapa etapa(Evento evento, String motivo) {
        return etapa(evento, motivo, (UUID) null);
    }

    public Etapa etapa(Evento evento, String motivo, UUID solicitacaoId) {
        return new Etapa(id, solicitacaoId, null, quem, ferramenta, parametros, evento, motivo, List.of());
    }

    public Etapa etapa(Evento evento, String motivo, Pagamento pagamento) {
        return new Etapa(id, pagamento.solicitacaoId(), pagamento.id(), quem, ferramenta, parametros, evento, motivo, List.of());
    }

    public Chamada comId(UUID outro) {
        return new Chamada(outro, quem, ferramenta, parametros);
    }
}
