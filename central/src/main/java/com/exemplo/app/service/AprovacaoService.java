package com.exemplo.app.service;

import com.exemplo.app.client.SalaDePedidos;
import com.exemplo.app.model.Pagamento;
import com.exemplo.app.model.Pedido;
import com.exemplo.app.model.Prazo;
import com.exemplo.app.model.Quem;
import com.exemplo.app.model.Resolucao;
import com.exemplo.app.model.Resolucao.Tipo;
import com.exemplo.app.model.Solicitacao;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Uma pessoa resolve a solicitação de outra. Aprovar confere tudo de novo, com as regras de agora, grava a decisão e só então manda
 * pagar. Se a sala não responde, a solicitação fica aprovada até PagamentoService saber o que aconteceu.
 */
@Service
public class AprovacaoService {

    private final ResolucaoService resolucoes;
    private final SalaDePedidos pedidos;
    private final PagamentoService pagador;

    AprovacaoService(ResolucaoService resolucoes, SalaDePedidos pedidos, PagamentoService pagador) {
        this.resolucoes = resolucoes;
        this.pedidos = pedidos;
        this.pagador = pagador;
    }

    /** Fora de transação: a conversa com as salas não prende trava. Por isso se confere antes de perguntar pelo pedido e de novo depois. */
    public Resolucao aprova(Quem quem, UUID id) {
        Prazo prazo = Prazo.de(ChamadaService.PRAZO);
        ResolucaoService.Passo passo = resolucoes.confere(quem, id);
        if (passo.resposta() != null) {
            return passo.resposta();
        }
        Optional<BigDecimal> valor = pedidos.busca(passo.pedido(), prazo).map(Pedido::valor);
        passo = resolucoes.aprova(quem, id, valor);
        return passo.resposta() != null ? passo.resposta() : manda(passo.pagamento(), quem, prazo);
    }

    public Resolucao nega(Quem quem, UUID id, String motivo) {
        return resolucoes.nega(quem, id, motivo);
    }

    private Resolucao manda(Pagamento p, Quem quem, Prazo prazo) {
        ResultadoService.Fim fim = pagador.paga(p, Optional.of(quem), prazo);
        return switch (fim.situacao()) {
            case PAGO -> new Resolucao(Tipo.FEITA, Solicitacao.CONCLUIDA, PedidoDeAprovacaoService.feito(p.valor(), p.pedido()));
            case EM_ANDAMENTO -> new Resolucao(Tipo.FEITA, Solicitacao.APROVADA, "Aprovado. O pagamento ainda não foi confirmado");
            case NAO_PAGO -> {
                String situacao = resolucoes.situacao(p.solicitacaoId());
                yield new Resolucao(Tipo.RECUSADA, situacao, "Nada foi pago: " + fim.porque() + ". A solicitação está " + situacao + ".");
            }
        };
    }
}
