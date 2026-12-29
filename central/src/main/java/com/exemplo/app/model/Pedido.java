package com.exemplo.app.model;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;

/** A compra na loja. */
@Entity
@Table(name = "pedidos")
public class Pedido {

    @Id
    private Long numero;
    private String situacao;
    private LocalDate data;
    private BigDecimal valor;

    protected Pedido() {
    }

    public Long numero() {
        return numero;
    }

    public String situacao() {
        return situacao;
    }

    public LocalDate data() {
        return data;
    }

    public BigDecimal valor() {
        return valor;
    }
}
