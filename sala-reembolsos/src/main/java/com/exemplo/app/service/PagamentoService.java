package com.exemplo.app.service;

import com.exemplo.app.model.Pagamento;
import com.exemplo.app.model.Resultado;
import com.exemplo.app.repository.PagamentoRepository;
import com.exemplo.app.repository.PagamentoRepository.Registro;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Paga uma vez cada id, ou o encerra para sempre. Não decide se o reembolso pode: isso é da central. */
@Service
public class PagamentoService {

    private final PagamentoRepository pagamentos;

    PagamentoService(PagamentoRepository pagamentos) {
        this.pagamentos = pagamentos;
    }

    @Transactional
    public Resultado paga(Pagamento novo) {
        pagamentos.travaPedido(novo.pedido());
        Optional<Registro> antes = pagamentos.busca(novo.id());
        if (antes.isPresent()) {
            return jaRegistrado(antes.get(), novo);
        }
        // A segunda defesa. A primeira, com os limites da empresa, está na central.
        if (pagamentos.somaPaga(novo.pedido()).add(novo.valor()).compareTo(novo.valorDoPedido()) > 0) {
            return Resultado.PASSA_DO_PEDIDO;
        }
        // Encerrar não trava o pedido: pode ter chegado depois da busca acima.
        return pagamentos.incluiPago(novo) ? Resultado.PAGO : jaRegistrado(pagamentos.busca(novo.id()).orElseThrow(), novo);
    }

    @Transactional
    public Resultado encerra(UUID id) {
        pagamentos.incluiEncerrado(id);
        return pagamentos.busca(id).orElseThrow().pago() ? Resultado.PAGO : Resultado.ENCERRADO;
    }

    private static Resultado jaRegistrado(Registro registro, Pagamento novo) {
        if (!registro.pago()) {
            return Resultado.ENCERRADO;
        }
        return registro.pedido() == novo.pedido() && registro.valor().compareTo(novo.valor()) == 0 ? Resultado.PAGO : Resultado.OUTROS_DADOS;
    }
}
