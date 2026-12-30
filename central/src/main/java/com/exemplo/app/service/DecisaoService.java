package com.exemplo.app.service;

import com.exemplo.app.model.Chamada;
import com.exemplo.app.model.Evento;
import com.exemplo.app.model.Pagamento;
import com.exemplo.app.model.PedidoDeReembolso;
import com.exemplo.app.model.Resposta;
import com.exemplo.app.model.Solicitacao;
import com.exemplo.app.repository.PagamentoRepository;
import com.exemplo.app.repository.TravaRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Decide se um reembolso é direto, espera aprovação ou é negado, com a pessoa e o pedido travados. Cada método é uma transação, e a
 * decisão já está gravada quando ele volta: só depois se manda pagar.
 */
@Service
@Transactional
class DecisaoService {

    private final PortaService porta;
    private final TravaRepository travas;
    private final PagamentoRepository pagamentos;
    private final PedidoDeAprovacaoService aprovacoes;
    private final LimiteService limites;
    private final HistoricoService historico;
    private final Clock relogio;

    DecisaoService(PortaService porta, TravaRepository travas, PagamentoRepository pagamentos, PedidoDeAprovacaoService aprovacoes,
            LimiteService limites, HistoricoService historico, Clock relogio) {
        this.porta = porta;
        this.travas = travas;
        this.pagamentos = pagamentos;
        this.aprovacoes = aprovacoes;
        this.limites = limites;
        this.historico = historico;
        this.relogio = relogio;
    }

    /** O que já existe com este id, com a pessoa travada. */
    Passo procura(Chamada chamada, PedidoDeReembolso pedido) {
        Optional<Resposta> recusa = porta.recusa(chamada);
        if (recusa.isPresent()) {
            return new Passo.Respondida(recusa.get());
        }
        String pessoa = chamada.quem().pessoa();
        travas.pessoa(pessoa);
        Optional<Solicitacao> pedida = aprovacoes.daChamada(pessoa, pedido.idChamada());
        Optional<Pagamento> mandado = pagamentos.ultimo(pessoa, pedido.idChamada());
        boolean outrosDados = mandado.filter(p -> !pedido.mesmosDados(p.pedido(), p.valor())).isPresent()
                || pedida.filter(s -> !pedido.mesmosDados(s.pedido(), s.valor())).isPresent();
        if (outrosDados) {
            // Fica com um id só dela: não é a mesma chamada de antes, e sim outra que tentou usar o id dela.
            return new Passo.Respondida(porta.nega(chamada.comId(UUID.randomUUID()), "este id já foi usado com outro valor ou outro pedido"));
        }
        if (pedida.isPresent()) {
            return new Passo.Respondida(aprovacoes.repete(chamada, pedida.get()));
        }
        if (mandado.isEmpty()) {
            return new Passo.Livre(Optional.empty());
        }
        Pagamento p = mandado.get();
        return switch (p.situacao()) {
            case EM_ANDAMENTO -> new Passo.EmAndamento(p);
            case PAGO -> new Passo.Respondida(repetePago(chamada, p));
            case NAO_PAGO -> new Passo.Livre(Optional.of(p.valorDoPedido()));
        };
    }

    /** Procura outra vez, agora com a trava que vale até o fim: enquanto se perguntava pelo pedido, outra chamada igual pode ter chegado. */
    Passo decide(Chamada chamada, PedidoDeReembolso pedido, Optional<BigDecimal> valorDoPedido) {
        Passo achado = procura(chamada, pedido);
        if (!(achado instanceof Passo.Livre)) {
            return achado;
        }
        if (valorDoPedido.isEmpty()) {
            return new Passo.Respondida(porta.nega(chamada, "pedido não encontrado"));
        }
        travas.pedido(pedido.pedido());
        Instant agora = relogio.instant();
        Optional<LimiteService.Demais> demais = limites.aoPedir(chamada.quem(), pedido, valorDoPedido.get(), agora);
        if (demais.isPresent()) {
            String motivo = demais.get().motivo();
            return new Passo.Respondida(demais.get().proibido() ? porta.nega(chamada, motivo)
                    : aprovacoes.cria(chamada, pedido, valorDoPedido.get(), agora, motivo));
        }
        Pagamento p = Pagamento.direto(pedido, chamada.quem(), valorDoPedido.get(), agora);
        pagamentos.inclui(p);
        historico.registra(chamada.etapa(Evento.PERMITIDO, limites.permitido(chamada.quem()), p));
        return new Passo.Direto(p);
    }

    Resposta repetePago(Chamada chamada, Pagamento p) {
        if (historico.terminouConcluida(chamada.id())) {
            historico.registra(chamada.etapa(Evento.PERMITIDO, "Chamada repetida: já estava pago, e nada foi pago de novo"));
        } else {
            historico.registra(chamada.etapa(Evento.CONCLUIDO, "Já estava pago: a repetição esclareceu o resultado"));
        }
        return concluido(p);
    }

    static Resposta concluido(Pagamento p) {
        return Resposta.concluido(PedidoDeAprovacaoService.feito(p.valor(), p.pedido()));
    }
}
