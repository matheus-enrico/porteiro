package com.exemplo.app.model;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Um reembolso que espera a aprovação de uma pessoa. */
@Entity
@Table(name = "solicitacoes")
public class Solicitacao {

    public static final String AGUARDANDO = "aguardando";
    public static final String VENCIDA = "vencida";

    @Id
    private UUID id;
    private String idChamada;
    private Long pedido;
    private BigDecimal valor;
    private String motivo;
    private String pessoa;
    private String equipe;
    private String ia;
    private String situacao;
    private Instant criadaEm;
    private Instant venceEm;

    protected Solicitacao() {
    }

    public Solicitacao(PedidoDeReembolso pedido, Quem quem, Instant agora, Instant venceEm) {
        this.id = UUID.randomUUID();
        this.idChamada = pedido.idChamada();
        this.pedido = pedido.pedido();
        this.valor = pedido.valor();
        this.motivo = pedido.motivo();
        this.pessoa = quem.pessoa();
        this.equipe = quem.equipe().orElseThrow();
        this.ia = quem.ia();
        this.situacao = AGUARDANDO;
        this.criadaEm = agora;
        this.venceEm = venceEm;
    }

    /** Quem decide que venceu é o prazo, mesmo que ninguém tenha marcado ainda. */
    public String situacaoEm(Instant agora) {
        return AGUARDANDO.equals(situacao) && !venceEm.isAfter(agora) ? VENCIDA : situacao;
    }

    public UUID id() {
        return id;
    }

    public Long pedido() {
        return pedido;
    }

    public BigDecimal valor() {
        return valor;
    }

    public Instant venceEm() {
        return venceEm;
    }
}
