package com.exemplo.app.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Uma ordem à sala-reembolsos. O id é da central, e cada um só é mandado pagar uma vez. {@code solicitacaoId} é nulo quando o
 * reembolso foi direto, e {@code motivo} é o texto da IA.
 */
public record Pagamento(UUID id, long pedido, BigDecimal valor, BigDecimal valorDoPedido, String pessoa, String equipe, String ia, String motivo,
        String idChamada, UUID solicitacaoId, Situacao situacao, Instant criadoEm) {

    /** Só {@code NAO_PAGO} sai da conta dos limites: em andamento pode já ter sido pago. */
    public enum Situacao {
        EM_ANDAMENTO, PAGO, NAO_PAGO;

        public String nome() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Situacao de(String nome) {
            return valueOf(nome.toUpperCase(Locale.ROOT));
        }
    }

    public static Pagamento direto(PedidoDeReembolso pedido, Quem quem, BigDecimal valorDoPedido, Instant agora) {
        return new Pagamento(UUID.randomUUID(), pedido.pedido(), pedido.valor(), valorDoPedido, quem.pessoa(), quem.equipe().orElseThrow(), quem.ia(),
                pedido.motivo(), pedido.idChamada(), null, Situacao.EM_ANDAMENTO, agora);
    }

    /** O que uma pessoa aprovou. O id único é o da chamada que pediu. */
    public static Pagamento aprovado(Solicitacao s, BigDecimal valorDoPedido, Instant agora) {
        return new Pagamento(UUID.randomUUID(), s.pedido(), s.valor(), valorDoPedido, s.pessoa(), s.equipe(), s.quemPediu().ia(), s.motivo(),
                s.idChamada(), s.id(), Situacao.EM_ANDAMENTO, agora);
    }

    public Quem quemPediu() {
        return new Quem(pessoa, pessoa, List.of(equipe), ia);
    }

    /** O que a IA enviou, como fica no histórico. */
    public Map<String, String> parametros() {
        return parametros(pedido, valor, motivo, idChamada);
    }

    static Map<String, String> parametros(long pedido, BigDecimal valor, String motivo, String idChamada) {
        Map<String, String> campos = new LinkedHashMap<>();
        campos.put("pedido", String.valueOf(pedido));
        campos.put("valor", valor.toPlainString());
        campos.put("motivo", motivo);
        campos.put("id", idChamada);
        return campos;
    }
}
