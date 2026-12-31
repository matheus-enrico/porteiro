package com.exemplo.app.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** O que a IA recebe. Dinheiro sai como texto, com duas casas, para ninguém arredondar no caminho. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Resposta(String resultado, String mensagem, DadosDoPedido pedido, UUID solicitacao, Instant venceEm) {

    /** Nenhum texto livre da loja vai para a IA: só situação, data e valor. */
    public record DadosDoPedido(long numero, String situacao, LocalDate data, String valor) {
    }

    public static final String NEGADO = "negado";
    private static final String FALHOU = "falhou";
    private static final String CONCLUIDO = "concluído";

    public static Resposta negado(String mensagem) {
        return new Resposta(NEGADO, mensagem, null, null, null);
    }

    public static Resposta concluido(String mensagem) {
        return new Resposta(CONCLUIDO, mensagem, null, null, null);
    }

    /** Não deu para fazer, ou para saber se foi feito. A mensagem manda tentar de novo. */
    public static Resposta falhou(String mensagem) {
        return new Resposta(FALHOU, mensagem, null, null, null);
    }

    public static Resposta consulta(Pedido pedido) {
        return new Resposta(CONCLUIDO, "Pedido encontrado", new DadosDoPedido(pedido.numero(), pedido.situacao(), pedido.data(),
                pedido.valor().toPlainString()), null, null);
    }

    public static Resposta solicitacao(Solicitacao solicitacao, String situacao, String mensagem) {
        return new Resposta(situacao, mensagem, null, solicitacao.id(), solicitacao.venceEm());
    }

    /** A solicitação que já foi paga. */
    public static Resposta concluida(Solicitacao solicitacao, String mensagem) {
        return solicitacao(solicitacao, CONCLUIDO, mensagem);
    }

    /** A IA precisa ver que não conseguiu o que pediu. */
    public boolean semSucesso() {
        return NEGADO.equals(resultado) || FALHOU.equals(resultado);
    }
}
