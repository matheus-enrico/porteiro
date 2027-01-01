package com.exemplo.app.service;

import com.exemplo.app.model.Evento;
import com.exemplo.app.model.Ferramenta;
import com.exemplo.app.model.Quem;
import com.exemplo.app.model.Solicitacao;
import com.exemplo.app.model.TipoDeBloqueio;
import com.exemplo.app.repository.SolicitacaoRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** O que um bloqueio leva junto. Na transação dele, que segura a trava das ações sozinha: não há outra aberta além das que se acham aqui. */
@Service
@Transactional(propagation = Propagation.MANDATORY)
class CancelamentoService {

    private final SolicitacaoRepository solicitacoes;
    private final PropostaService propostas;
    private final HistoricoService historico;

    CancelamentoService(SolicitacaoRepository solicitacoes, PropostaService propostas, HistoricoService historico) {
        this.solicitacoes = solicitacoes;
        this.propostas = propostas;
        this.historico = historico;
    }

    /** Devolve a frase que conta o que foi cancelado. */
    String cancela(Quem quem, TipoDeBloqueio tipo, String alvo, Instant agora) {
        String frase = frase(solicitacoes(quem, tipo, alvo, agora));
        return tipo == TipoDeBloqueio.PESSOA && propostas.cancelaDaPessoa(quem, alvo) ? frase + " A proposta de regras aberta também foi cancelada." : frase;
    }

    /** As que já venceram ficam para a rotina delas: o prazo decidiu antes do bloqueio. */
    private int solicitacoes(Quem quem, TipoDeBloqueio tipo, String alvo, Instant agora) {
        List<Solicitacao> abertas = switch (tipo) {
            case PESSOA -> solicitacoes.abertasDaPessoa(alvo, agora);
            case IA -> solicitacoes.abertasDaIa(alvo, agora);
            // Só reembolsar cria solicitação.
            case FERRAMENTA -> Ferramenta.REEMBOLSAR_PEDIDO.nome().equals(alvo) ? solicitacoes.abertas(agora) : List.of();
        };
        for (Solicitacao s : abertas) {
            s.encerra(Solicitacao.CANCELADA, quem.pessoa(), agora);
            historico.registra(SolicitacaoService.chamadaQueCriou(s).etapa(Evento.CANCELADO, "Cancelada pelo bloqueio " + tipo.dela() + " " + alvo, s.id()));
        }
        return abertas.size();
    }

    private static String frase(int quantas) {
        return switch (quantas) {
            case 0 -> "Não havia solicitação aberta.";
            case 1 -> "1 solicitação aberta foi cancelada.";
            default -> quantas + " solicitações abertas foram canceladas.";
        };
    }
}
