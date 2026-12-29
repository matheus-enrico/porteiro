package com.exemplo.app.service;

import com.exemplo.app.model.Pedido;
import com.exemplo.app.model.PedidoDeReembolso;
import com.exemplo.app.model.Reembolso;
import com.exemplo.app.model.Solicitacao;
import com.exemplo.app.repository.PedidoRepository;
import com.exemplo.app.repository.ReembolsoRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** O que as ferramentas fazem na loja, sem nenhuma regra: é a parte que sai da central quando as salas existirem. */
@Service
class LojaService {

    private final PedidoRepository pedidos;
    private final ReembolsoRepository reembolsos;

    LojaService(PedidoRepository pedidos, ReembolsoRepository reembolsos) {
        this.pedidos = pedidos;
        this.reembolsos = reembolsos;
    }

    Optional<Pedido> consulta(long numero) {
        return pedidos.findById(numero);
    }

    /** O pedido, segurado até o fim da transação: ninguém mais mexe nos reembolsos dele. */
    Optional<Pedido> segura(long numero) {
        return pedidos.trava(numero);
    }

    /** Quanto já foi pago deste pedido. */
    BigDecimal reembolsado(long numero) {
        return reembolsos.somaDoPedido(numero);
    }

    void paga(Solicitacao solicitacao, Instant agora) {
        reembolsos.saveAndFlush(new Reembolso(solicitacao, agora));
    }

    void paga(PedidoDeReembolso pedido, String pessoa, Instant agora) {
        reembolsos.saveAndFlush(new Reembolso(pedido, pessoa, agora));
    }
}
