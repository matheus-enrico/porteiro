package com.exemplo.app.service;

import static com.exemplo.app.service.Texto.euros;

import com.exemplo.app.model.Chamada;
import com.exemplo.app.model.Evento;
import com.exemplo.app.model.PedidoDeReembolso;
import com.exemplo.app.model.Resposta;
import com.exemplo.app.model.Solicitacao;
import com.exemplo.app.repository.SolicitacaoRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** As solicitações do lado da IA: criar uma, repetir a chamada que a criou e ver como está. Sempre na transação de quem chama. */
@Service
@Transactional(propagation = Propagation.MANDATORY)
class PedidoDeAprovacaoService {

    private final PortaService porta;
    private final LimiteService limites;
    private final SolicitacaoRepository solicitacoes;
    private final HistoricoService historico;
    private final Clock relogio;

    PedidoDeAprovacaoService(PortaService porta, LimiteService limites, SolicitacaoRepository solicitacoes, HistoricoService historico, Clock relogio) {
        this.porta = porta;
        this.limites = limites;
        this.solicitacoes = solicitacoes;
        this.historico = historico;
        this.relogio = relogio;
    }

    Optional<Solicitacao> daChamada(String pessoa, String idChamada) {
        return solicitacoes.findByPessoaAndIdChamada(pessoa, idChamada);
    }

    Resposta cria(Chamada chamada, PedidoDeReembolso pedido, BigDecimal valorDoPedido, Instant agora, String motivo) {
        Instant prazo = agora.plus(limites.prazoDaAprovacao());
        Solicitacao nova = solicitacoes.saveAndFlush(new Solicitacao(pedido, valorDoPedido, chamada.quem(), motivo,
                agora.truncatedTo(ChronoUnit.MICROS), prazo.truncatedTo(ChronoUnit.MICROS)));
        historico.registra(chamada.etapa(Evento.AGUARDANDO, motivo, nova.id()));
        return Resposta.solicitacao(nova, Solicitacao.AGUARDANDO, motivo + ". Uma pessoa precisa aprovar no painel. Nada foi pago ainda.");
    }

    Resposta repete(Chamada chamada, Solicitacao solicitacao) {
        String situacao = solicitacao.situacaoEm(relogio.instant());
        return switch (situacao) {
            case Solicitacao.AGUARDANDO -> {
                historico.registra(chamada.etapa(Evento.AGUARDANDO, "Chamada repetida: a solicitação é a mesma", solicitacao.id()));
                yield Resposta.solicitacao(solicitacao, situacao, "Esta solicitação já existia. Nada novo foi criado.");
            }
            case Solicitacao.APROVADA -> {
                historico.registra(chamada.etapa(Evento.AGUARDANDO, "Chamada repetida: já aprovada, à espera da confirmação do pagamento", solicitacao.id()));
                yield Resposta.solicitacao(solicitacao, situacao, "Esta solicitação já foi aprovada. O pagamento ainda não foi confirmado.");
            }
            case Solicitacao.CONCLUIDA -> {
                historico.registra(chamada.etapa(Evento.PERMITIDO, "Chamada repetida: já estava pago, e nada foi pago de novo", solicitacao.id()));
                yield Resposta.concluida(solicitacao, feito(solicitacao.valor(), solicitacao.pedido()));
            }
            default -> {
                historico.registra(chamada.etapa(Evento.NEGADO, "Chamada repetida: a solicitação já está " + situacao + ", e nada novo foi criado",
                        solicitacao.id()));
                yield Resposta.solicitacao(solicitacao, situacao, "Esta solicitação já existia. Nada novo foi criado.");
            }
        };
    }

    /** A situação, só para quem criou. Para outra pessoa é como se não existisse: nem isso ela fica sabendo. */
    Resposta ve(Chamada chamada, UUID id) {
        Optional<Resposta> recusa = porta.recusa(chamada);
        if (recusa.isPresent()) {
            return recusa.get();
        }
        Optional<Solicitacao> achada = solicitacoes.findById(id).filter(s -> s.pessoa().equals(chamada.quem().pessoa()));
        if (achada.isEmpty()) {
            return porta.nega(chamada, "solicitação não encontrada");
        }
        Solicitacao solicitacao = achada.get();
        String situacao = solicitacao.situacaoEm(relogio.instant());
        // Sem o id da solicitação na linha: quem audita não quer cada olhada da IA no meio do caminho dela.
        historico.registra(chamada.etapa(Evento.PERMITIDO, "Foi esta pessoa que criou a solicitação"));
        historico.registra(chamada.etapa(Evento.CONCLUIDO, "Situação devolvida: " + (Solicitacao.CONCLUIDA.equals(situacao) ? "concluída" : situacao)));
        return switch (situacao) {
            case Solicitacao.AGUARDANDO -> Resposta.solicitacao(solicitacao, situacao, "Uma pessoa ainda precisa aprovar no painel. Nada foi pago ainda.");
            case Solicitacao.APROVADA -> Resposta.solicitacao(solicitacao, situacao, "Uma pessoa aprovou. O pagamento ainda não foi confirmado.");
            case Solicitacao.CONCLUIDA -> Resposta.solicitacao(solicitacao, "concluída", feito(solicitacao.valor(), solicitacao.pedido()));
            default -> Resposta.solicitacao(solicitacao, situacao, "Nada foi pago.");
        };
    }

    static String feito(BigDecimal valor, long pedido) {
        return "Reembolso de " + euros(valor) + " do pedido " + pedido + " feito.";
    }
}
