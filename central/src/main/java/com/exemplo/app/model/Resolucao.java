package com.exemplo.app.model;

/** O que aconteceu quando alguém tentou aprovar ou negar. {@code situacao} é como a solicitação ficou. */
public record Resolucao(Tipo tipo, String situacao, String mensagem) {

    public enum Tipo {
        /** Aconteceu o que a pessoa pediu. */
        FEITA,
        /** Já estava encerrada, ou a regra a encerrou agora. */
        RECUSADA, SEM_PERMISSAO, NAO_ENCONTRADA
    }
}
