package com.exemplo.app.controller.dto;

import com.exemplo.app.model.SolicitacaoNaFila;
import java.time.Instant;
import java.util.UUID;

/** {@code textoDaIa} é o único campo que o Porteiro não conferiu. {@code encerradaEm} é nulo enquanto aguarda. */
public record SolicitacaoDaTela(UUID id, long pedido, String valorDoPedido, String valor, String textoDaIa, String porque, String pessoa, String nome,
        String ia, String situacao, Instant criadaEm, Instant venceEm, Instant encerradaEm, String resolvidaPor, String nomeDeQuemResolveu) {

    public static SolicitacaoDaTela de(SolicitacaoNaFila s) {
        return new SolicitacaoDaTela(s.id(), s.pedido(), s.valorDoPedido().toPlainString(), s.valor().toPlainString(), s.textoDaIa(), s.porque(),
                s.pessoa(), s.nome(), s.ia(), s.situacao(), s.criadaEm(), s.venceEm(), s.encerradaEm(), s.resolvidaPor(), s.nomeDeQuemResolveu());
    }
}
