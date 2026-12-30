package com.exemplo.app.service;

import com.exemplo.app.client.SalaDeReembolsos.Dito;
import com.exemplo.app.model.Chamada;
import com.exemplo.app.model.Evento;
import com.exemplo.app.model.Ferramenta;
import com.exemplo.app.model.Pagamento;
import com.exemplo.app.model.Pagamento.Situacao;
import com.exemplo.app.model.Solicitacao;
import com.exemplo.app.repository.BloqueioRepository;
import com.exemplo.app.repository.PagamentoRepository;
import com.exemplo.app.repository.SolicitacaoRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Grava o que a sala disse de um pagamento: nele, no histórico e na solicitação. Na transação de quem segura a linha do pagamento. */
@Service
@Transactional(propagation = Propagation.MANDATORY)
class ResultadoService {

    /** {@code EM_ANDAMENTO} é "ninguém sabe ainda". {@code porque} só existe quando não foi pago. */
    record Fim(Situacao situacao, String porque) {

        static final Fim PAGO = new Fim(Situacao.PAGO, null);
        static final Fim SEM_RESPOSTA = new Fim(Situacao.EM_ANDAMENTO, null);
    }

    private final PagamentoRepository pagamentos;
    private final SolicitacaoRepository solicitacoes;
    private final BloqueioRepository bloqueios;
    private final HistoricoService historico;
    private final Clock relogio;

    ResultadoService(PagamentoRepository pagamentos, SolicitacaoRepository solicitacoes, BloqueioRepository bloqueios, HistoricoService historico,
            Clock relogio) {
        this.pagamentos = pagamentos;
        this.solicitacoes = solicitacoes;
        this.bloqueios = bloqueios;
        this.historico = historico;
        this.relogio = relogio;
    }

    Fim anota(Pagamento p, Dito dito) {
        return switch (dito) {
            case SEM_RESPOSTA -> Fim.SEM_RESPOSTA;
            case PAGO -> pago(p);
            case ENCERRADO -> naoPago(p, "a sala encerrou este pagamento");
            case PASSA_DO_PEDIDO -> naoPago(p, "a sala recusou, porque passa do valor do pedido");
            case OUTROS_DADOS -> naoPago(p, "a sala recusou, porque já tinha este id com outros dados");
        };
    }

    private Fim pago(Pagamento p) {
        Instant agora = relogio.instant();
        pagamentos.resolve(p.id(), Situacao.PAGO, agora);
        solicitacaoDe(p).ifPresent(s -> s.conclui(agora));
        historico.registra(chamadaDe(p).etapa(Evento.CONCLUIDO, "Pago uma vez", p));
        return Fim.PAGO;
    }

    Fim naoPago(Pagamento p, String porque) {
        Instant agora = relogio.instant();
        pagamentos.resolve(p.id(), Situacao.NAO_PAGO, agora);
        historico.registra(chamadaDe(p).etapa(Evento.FALHOU, "nada foi pago: " + porque, p));
        solicitacaoDe(p).ifPresent(s -> devolve(s, p, agora));
        return new Fim(Situacao.NAO_PAGO, porque);
    }

    /** Volta à fila. Mas o bloqueio que veio depois da aprovação teria cancelado esta também, se a tivesse achado aberta. */
    private void devolve(Solicitacao s, Pagamento p, Instant agora) {
        bloqueios.entre(p.pessoa(), p.ia(), Ferramenta.REEMBOLSAR_PEDIDO.nome(), s.resolvidaEm(), s.venceEm()).ifPresentOrElse(b -> {
            s.encerra(Solicitacao.CANCELADA, b.por(), agora);
            historico.registra(chamadaDe(p).etapa(Evento.CANCELADO, "Cancelada pelo bloqueio " + AlvoService.tipo(b.tipo()).dela() + " " + b.alvo(), s.id()));
        }, s::reabre);
    }

    private Optional<Solicitacao> solicitacaoDe(Pagamento p) {
        return Optional.ofNullable(p.solicitacaoId()).flatMap(solicitacoes::trava);
    }

    /** A chamada da IA que pediu: o resultado se junta a ela, mesmo que chegue muito depois. */
    private static Chamada chamadaDe(Pagamento p) {
        return new Chamada(PagamentoService.idNoHistorico(p.pessoa(), p.idChamada()), p.quemPediu(), Ferramenta.REEMBOLSAR_PEDIDO.nome(), p.parametros());
    }
}
