package com.exemplo.app.service;

import static com.exemplo.app.service.Texto.euros;

import com.exemplo.app.model.Chamada;
import com.exemplo.app.model.Evento;
import com.exemplo.app.model.Pedido;
import com.exemplo.app.model.PedidoDeReembolso;
import com.exemplo.app.model.Reembolso;
import com.exemplo.app.model.Regras;
import com.exemplo.app.model.Resposta;
import com.exemplo.app.model.Solicitacao;
import com.exemplo.app.repository.ReembolsoRepository;
import com.exemplo.app.repository.SolicitacaoRepository;
import com.exemplo.app.repository.TravaRepository;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Decide se um reembolso é direto, espera aprovação ou é negado, e paga o direto. Tudo com a pessoa e o pedido travados. */
@Service
class ReembolsoService {

    private final TravaRepository travas;
    private final LojaService loja;
    private final ReembolsoRepository reembolsos;
    private final SolicitacaoRepository solicitacoes;
    private final HistoricoService historico;
    private final Regras regras;
    private final Clock relogio;

    ReembolsoService(TravaRepository travas, LojaService loja, ReembolsoRepository reembolsos, SolicitacaoRepository solicitacoes,
            HistoricoService historico, Regras regras, Clock relogio) {
        this.travas = travas;
        this.loja = loja;
        this.reembolsos = reembolsos;
        this.solicitacoes = solicitacoes;
        this.historico = historico;
        this.regras = regras;
        this.relogio = relogio;
    }

    /** O id da chamada no histórico sai do id único: quando a IA repete, as linhas novas se juntam às da primeira vez. */
    static UUID idNoHistorico(String pessoa, String idChamada) {
        return UUID.nameUUIDFromBytes((pessoa + "\n" + idChamada).getBytes(StandardCharsets.UTF_8));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    Resposta executa(Chamada nova, PedidoDeReembolso pedido) {
        String pessoa = nova.quem().pessoa();
        travas.pessoa(pessoa);
        Chamada chamada = nova.comId(idNoHistorico(pessoa, pedido.idChamada()));

        Optional<Reembolso> pago = reembolsos.findByPessoaAndIdChamada(pessoa, pedido.idChamada());
        Optional<Solicitacao> pedida = solicitacoes.findByPessoaAndIdChamada(pessoa, pedido.idChamada());
        boolean outrosDados = pago.filter(r -> !pedido.mesmosDados(r.pedido(), r.valor())).isPresent()
                || pedida.filter(s -> !pedido.mesmosDados(s.pedido(), s.valor())).isPresent();
        if (outrosDados) {
            // Fica com o id novo: não é a mesma chamada de antes, e sim outra que tentou usar o id dela.
            return nega(nova, "este id já foi usado com outro valor ou outro pedido");
        }
        if (pago.isPresent()) {
            return repetePago(chamada, pedido);
        }
        return pedida.isPresent() ? repeteSolicitacao(chamada, pedida.get()) : decide(chamada, pedido);
    }

    private Resposta repetePago(Chamada chamada, PedidoDeReembolso pedido) {
        if (historico.temResultado(chamada.id())) {
            historico.registra(chamada.etapa(Evento.PERMITIDO, "Chamada repetida: já estava pago, e nada foi pago de novo"));
        } else {
            historico.registra(chamada.etapa(Evento.CONCLUIDO, "Já estava pago: a repetição esclareceu o resultado"));
        }
        return concluido(pedido);
    }

    private Resposta repeteSolicitacao(Chamada chamada, Solicitacao solicitacao) {
        historico.registra(chamada.etapa(Evento.AGUARDANDO, "Chamada repetida: a solicitação é a mesma", solicitacao.id()));
        return Resposta.solicitacao(solicitacao, solicitacao.situacaoEm(relogio.instant()), "Esta solicitação já existia. Nada novo foi criado.");
    }

    private Resposta decide(Chamada chamada, PedidoDeReembolso pedido) {
        Optional<Pedido> achado = loja.segura(pedido.pedido());
        if (achado.isEmpty()) {
            return nega(chamada, "pedido não encontrado");
        }
        Instant agora = relogio.instant();
        BigDecimal soma = pedido.valor().add(reembolsos.somaDoPedido(pedido.pedido())).add(solicitacoes.somaAbertaDoPedido(pedido.pedido(), agora));
        if (soma.compareTo(achado.get().valor()) > 0) {
            return nega(chamada, "passa do valor do pedido, somando os reembolsos dele");
        }
        Regras.Reembolso regra = regras.equipes().get(chamada.quem().equipe().orElseThrow()).reembolsarPedido();
        if (soma.compareTo(regra.valorComAprovacao()) > 0) {
            return nega(chamada, "passa de " + euros(regra.valorComAprovacao()) + " no pedido, e nem com aprovação é permitido");
        }
        if (soma.compareTo(regra.valorDireto()) > 0) {
            return pedeAprovacao(chamada, pedido, agora, "Passa de " + euros(regra.valorDireto()) + " no pedido");
        }
        BigDecimal hoje = reembolsos.somaDiretaDesde(chamada.quem().pessoa(), comecoDoDia(agora));
        if (hoje.add(pedido.valor()).compareTo(regras.reembolsoDiretoPorDia()) > 0) {
            return pedeAprovacao(chamada, pedido, agora, "Já fez " + euros(hoje) + " diretos hoje");
        }
        historico.registra(chamada.etapa(Evento.PERMITIDO, "Até " + euros(regra.valorDireto()) + " no pedido"));
        loja.paga(pedido, chamada.quem().pessoa(), agora);
        historico.registra(chamada.etapa(Evento.CONCLUIDO, "Pago uma vez"));
        return concluido(pedido);
    }

    private Resposta pedeAprovacao(Chamada chamada, PedidoDeReembolso pedido, Instant agora, String motivo) {
        Instant prazo = agora.plus(Duration.ofMinutes(regras.prazoDaSolicitacaoMinutos()));
        Solicitacao nova = solicitacoes.saveAndFlush(new Solicitacao(pedido, chamada.quem(), agora.truncatedTo(ChronoUnit.MICROS), prazo.truncatedTo(ChronoUnit.MICROS)));
        historico.registra(chamada.etapa(Evento.AGUARDANDO, motivo, nova.id()));
        return Resposta.solicitacao(nova, Solicitacao.AGUARDANDO, motivo + ". Uma pessoa precisa aprovar no painel. Nada foi pago ainda.");
    }

    private Resposta nega(Chamada chamada, String motivo) {
        historico.registra(chamada.etapa(Evento.NEGADO, motivo));
        return Resposta.negado(motivo);
    }

    private static Resposta concluido(PedidoDeReembolso pedido) {
        return Resposta.concluido("Reembolso de " + euros(pedido.valor()) + " do pedido " + pedido.pedido() + " feito.");
    }

    private Instant comecoDoDia(Instant agora) {
        return ZonedDateTime.ofInstant(agora, regras.fuso()).toLocalDate().atStartOfDay(regras.fuso()).toInstant();
    }
}
