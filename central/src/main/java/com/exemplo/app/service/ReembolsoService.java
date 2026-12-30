package com.exemplo.app.service;

import com.exemplo.app.client.SalaDePedidos;
import com.exemplo.app.model.Chamada;
import com.exemplo.app.model.Pagamento;
import com.exemplo.app.model.Pagamento.Situacao;
import com.exemplo.app.model.Pedido;
import com.exemplo.app.model.PedidoDeReembolso;
import com.exemplo.app.model.Prazo;
import com.exemplo.app.model.Resposta;
import com.exemplo.app.repository.PagamentoRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** Conduz um reembolso: decide, pergunta à sala-pedidos e manda pagar, sem prender conexão nem trava enquanto espera uma sala. */
@Service
class ReembolsoService {

    private static final Duration ENTRE_OLHADAS = Duration.ofMillis(100);
    private static final String SEM_CONFIRMACAO = "Não deu para confirmar o pagamento. Tente de novo com o mesmo id: nunca é pago duas vezes.";

    private final DecisaoService decisoes;
    private final SalaDePedidos pedidos;
    private final PagamentoRepository pagamentos;
    private final PagamentoService pagador;
    private final Clock relogio;

    ReembolsoService(DecisaoService decisoes, SalaDePedidos pedidos, PagamentoRepository pagamentos, PagamentoService pagador, Clock relogio) {
        this.decisoes = decisoes;
        this.pedidos = pedidos;
        this.pagamentos = pagamentos;
        this.pagador = pagador;
        this.relogio = relogio;
    }

    /** Fora de transação: entre uma e outra se fala com as salas, sem prender conexão nem trava. */
    Resposta executa(Chamada chamada, PedidoDeReembolso pedido, Prazo prazo) {
        Passo passo = semEspera(chamada, decisoes.procura(chamada, pedido), prazo);
        if (passo instanceof Passo.Livre(Optional<BigDecimal> conhecido)) {
            Optional<BigDecimal> valor = conhecido.or(() -> pedidos.busca(pedido.pedido(), prazo).map(Pedido::valor));
            passo = semEspera(chamada, decisoes.decide(chamada, pedido, valor), prazo);
        }
        return switch (passo) {
            case Passo.Respondida(Resposta resposta) -> resposta;
            case Passo.Direto(Pagamento p) -> manda(p, prazo);
            // Só se outra chamada igual começou e terminou sem pagar enquanto esta era decidida.
            default -> Resposta.falhou(SEM_CONFIRMACAO);
        };
    }

    /** Troca "em andamento" por uma resposta, ou por livre quando a sala diz que não pagou. */
    private Passo semEspera(Chamada chamada, Passo passo, Prazo prazo) {
        if (!(passo instanceof Passo.EmAndamento(Pagamento p))) {
            return passo;
        }
        if (p.criadoEm().plus(PagamentoService.EM_CURSO).isAfter(relogio.instant())) {
            return new Passo.Respondida(esperaAPrimeira(chamada, p, prazo));
        }
        return switch (pagador.esclarece(p.id(), prazo).situacao()) {
            case EM_ANDAMENTO -> new Passo.Respondida(Resposta.falhou(SEM_CONFIRMACAO));
            case PAGO -> new Passo.Respondida(decisoes.repetePago(chamada, p));
            case NAO_PAGO -> new Passo.Livre(Optional.of(p.valorDoPedido()));
        };
    }

    /** A primeira ainda pode estar pagando: aqui só se olha, sem prender conexão entre uma olhada e outra. */
    private Resposta esperaAPrimeira(Chamada chamada, Pagamento p, Prazo prazo) {
        Situacao situacao = pagamentos.situacao(p.id());
        while (situacao == Situacao.EM_ANDAMENTO && prazo.resta().compareTo(ENTRE_OLHADAS) > 0 && dorme()) {
            situacao = pagamentos.situacao(p.id());
        }
        return switch (situacao) {
            case PAGO -> decisoes.repetePago(chamada, p);
            case NAO_PAGO -> Resposta.falhou("Nada foi pago. Tente de novo com o mesmo id.");
            case EM_ANDAMENTO -> Resposta.falhou("Ainda em andamento. Tente de novo com o mesmo id: nunca é pago duas vezes.");
        };
    }

    private static boolean dorme() {
        try {
            Thread.sleep(ENTRE_OLHADAS);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private Resposta manda(Pagamento p, Prazo prazo) {
        ResultadoService.Fim fim = pagador.paga(p, Optional.empty(), prazo);
        return switch (fim.situacao()) {
            case PAGO -> DecisaoService.concluido(p);
            case EM_ANDAMENTO -> Resposta.falhou(SEM_CONFIRMACAO);
            case NAO_PAGO -> Resposta.falhou("Nada foi pago: " + fim.porque() + ". Tente de novo com o mesmo id.");
        };
    }
}
