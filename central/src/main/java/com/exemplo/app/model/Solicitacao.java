package com.exemplo.app.model;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.DynamicUpdate;

/** Um reembolso que espera a aprovação de uma pessoa. O banco só deixa mudar como ela terminou: por isso {@code DynamicUpdate}. */
@Entity
@DynamicUpdate
@Table(name = "solicitacoes")
public class Solicitacao {

    public static final String AGUARDANDO = "aguardando";
    public static final String VENCIDA = "vencida";
    public static final String NEGADA = "negada";
    public static final String CANCELADA = "cancelada";
    /** Alguém aprovou, e a sala ainda não disse se pagou. */
    public static final String APROVADA = "aprovada";
    public static final String CONCLUIDA = "concluida";

    @Id
    private UUID id;
    private String idChamada;
    private Long pedido;
    private BigDecimal valor;
    private BigDecimal valorDoPedido;
    private String motivo;
    private String pessoa;
    private String equipe;
    private String ia;
    private String situacao;
    private Instant criadaEm;
    private Instant venceEm;
    private String porque;
    private String resolvidaPor;
    private Instant resolvidaEm;

    protected Solicitacao() {
    }

    public Solicitacao(PedidoDeReembolso pedido, BigDecimal valorDoPedido, Quem quem, String porque, Instant agora, Instant venceEm) {
        this.id = UUID.randomUUID();
        this.idChamada = pedido.idChamada();
        this.pedido = pedido.pedido();
        this.valor = pedido.valor();
        this.valorDoPedido = valorDoPedido;
        this.motivo = pedido.motivo();
        this.pessoa = quem.pessoa();
        this.equipe = quem.equipe().orElseThrow();
        this.ia = quem.ia();
        this.porque = porque;
        this.situacao = AGUARDANDO;
        this.criadaEm = agora;
        this.venceEm = venceEm;
    }

    /** Quem decide que venceu é o prazo, mesmo que ninguém tenha marcado ainda. */
    public String situacaoEm(Instant agora) {
        return AGUARDANDO.equals(situacao) && !venceEm.isAfter(agora) ? VENCIDA : situacao;
    }

    /** Encerra. {@code por} é nulo quando quem encerrou foi a regra, e não uma pessoa. */
    public void encerra(String como, String por, Instant quando) {
        this.situacao = como;
        this.resolvidaPor = por;
        this.resolvidaEm = quando;
    }

    /** A sala confirmou: quem aprovou continua sendo quem resolveu. */
    public void conclui(Instant quando) {
        encerra(CONCLUIDA, resolvidaPor, quando);
    }

    /** Aprovada, mas nada foi pago: volta à fila com o prazo de antes. Se ele já passou, está vencida. */
    public void reabre() {
        encerra(AGUARDANDO, null, null);
    }

    /** O prazo já diz quando foi: {@code resolvidaEm} fica vazio. */
    public void marcaVencida() {
        this.situacao = VENCIDA;
    }

    /** Quem pediu, como era na hora do pedido: a equipe guardada é a que vale na aprovação. */
    public Quem quemPediu() {
        return new Quem(pessoa, pessoa, List.of(equipe), ia);
    }

    /** O que a IA enviou, como fica no histórico. */
    public Map<String, String> parametros() {
        return Pagamento.parametros(pedido, valor, motivo, idChamada);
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

    public String pessoa() {
        return pessoa;
    }

    public String motivo() {
        return motivo;
    }

    public String resolvidaPor() {
        return resolvidaPor;
    }

    public Instant resolvidaEm() {
        return resolvidaEm;
    }

    public String equipe() {
        return equipe;
    }

    public String idChamada() {
        return idChamada;
    }

    public Instant criadaEm() {
        return criadaEm;
    }

    public Instant venceEm() {
        return venceEm;
    }
}
