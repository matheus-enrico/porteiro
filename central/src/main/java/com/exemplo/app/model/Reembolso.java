package com.exemplo.app.model;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Um pagamento feito. Nunca muda depois de gravado. */
@Entity
@Table(name = "reembolsos")
public class Reembolso {

    @Id
    private UUID id;
    private Long pedido;
    private BigDecimal valor;
    private String pessoa;
    private String idChamada;
    private UUID solicitacaoId;
    private Instant criadoEm;

    protected Reembolso() {
    }

    /** Reembolso direto, sem solicitação. */
    public Reembolso(PedidoDeReembolso pedido, String pessoa, Instant agora) {
        this.id = UUID.randomUUID();
        this.pedido = pedido.pedido();
        this.valor = pedido.valor();
        this.pessoa = pessoa;
        this.idChamada = pedido.idChamada();
        this.criadoEm = agora;
    }

    /** Reembolso que uma pessoa aprovou. O id único é o da chamada que pediu: a repetição dela encontra este pagamento. */
    public Reembolso(Solicitacao solicitacao, Instant agora) {
        this.id = UUID.randomUUID();
        this.pedido = solicitacao.pedido();
        this.valor = solicitacao.valor();
        this.pessoa = solicitacao.pessoa();
        this.idChamada = solicitacao.idChamada();
        this.solicitacaoId = solicitacao.id();
        this.criadoEm = agora;
    }

    public Long pedido() {
        return pedido;
    }

    public BigDecimal valor() {
        return valor;
    }

    public UUID solicitacaoId() {
        return solicitacaoId;
    }
}
