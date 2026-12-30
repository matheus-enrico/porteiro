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
        if (historico.terminouConcluida(chamada.id())) {
            historico.registra(chamada.etapa(Evento.PERMITIDO, "Chamada repetida: já estava pago, e nada foi pago de novo"));
        } else {
            historico.registra(chamada.etapa(Evento.CONCLUIDO, "Já estava pago: a repetição esclareceu o resultado"));
        }
        return concluido(pedido);
    }

    private Resposta repeteSolicitacao(Chamada chamada, Solicitacao solicitacao) {
        String situacao = solicitacao.situacaoEm(relogio.instant());
        historico.registra(Solicitacao.AGUARDANDO.equals(situacao)
                ? chamada.etapa(Evento.AGUARDANDO, "Chamada repetida: a solicitação é a mesma", solicitacao.id())
                : chamada.etapa(Evento.NEGADO, "Chamada repetida: a solicitação já está " + situacao + ", e nada novo foi criado", solicitacao.id()));
        return Resposta.solicitacao(solicitacao, situacao, "Esta solicitação já existia. Nada novo foi criado.");
    }

    /** A situação, só para quem criou. Para outra pessoa é como se não existisse: nem isso ela fica sabendo. */
    @Transactional(propagation = Propagation.MANDATORY)
    Resposta ve(Chamada chamada, UUID id) {
        Optional<Solicitacao> achada = solicitacoes.findById(id).filter(s -> s.pessoa().equals(chamada.quem().pessoa()));
        if (achada.isEmpty()) {
            return nega(chamada, "solicitação não encontrada");
        }
        Solicitacao solicitacao = achada.get();
        String situacao = solicitacao.situacaoEm(relogio.instant());
        // Sem o id da solicitação na linha: quem audita não quer cada olhada da IA no meio do caminho dela.
        historico.registra(chamada.etapa(Evento.PERMITIDO, "Foi esta pessoa que criou a solicitação"));
        historico.registra(chamada.etapa(Evento.CONCLUIDO, "Situação devolvida: " + (Solicitacao.CONCLUIDA.equals(situacao) ? "concluída" : situacao)));
        return switch (situacao) {
            case Solicitacao.AGUARDANDO -> Resposta.solicitacao(solicitacao, situacao, "Uma pessoa ainda precisa aprovar no painel. Nada foi pago ainda.");
            case Solicitacao.CONCLUIDA -> Resposta.solicitacao(solicitacao, "concluída", feito(solicitacao.valor(), solicitacao.pedido()));
            default -> Resposta.solicitacao(solicitacao, situacao, "Nada foi pago.");
        };
    }

    private Resposta decide(Chamada chamada, PedidoDeReembolso pedido) {
        Optional<Pedido> achado = loja.segura(pedido.pedido());
        if (achado.isEmpty()) {
            return nega(chamada, "pedido não encontrado");
        }
        Instant agora = relogio.instant();
        BigDecimal soma = pedido.valor().add(reembolsos.somaDoPedido(pedido.pedido())).add(solicitacoes.somaAbertaDoPedido(pedido.pedido(), agora));
        Regras.Reembolso regra = regras.equipes().get(chamada.quem().equipe().orElseThrow()).reembolsarPedido();
        Optional<String> demais = naoCabe(soma, achado.get(), regra);
        if (demais.isPresent()) {
            return nega(chamada, demais.get());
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

    /** O que nem com aprovação se paga. Vale ao pedir e, de novo, ao aprovar. */
    static Optional<String> naoCabe(BigDecimal soma, Pedido pedido, Regras.Reembolso regra) {
        if (soma.compareTo(pedido.valor()) > 0) {
            return Optional.of("passa do valor do pedido, somando os reembolsos dele");
        }
        return soma.compareTo(regra.valorComAprovacao()) > 0
                ? Optional.of("passa de " + euros(regra.valorComAprovacao()) + " no pedido, e nem com aprovação é permitido") : Optional.empty();
    }

    private Resposta pedeAprovacao(Chamada chamada, PedidoDeReembolso pedido, Instant agora, String motivo) {
        Instant prazo = agora.plus(Duration.ofMinutes(regras.prazoDaSolicitacaoMinutos()));
        Solicitacao nova = solicitacoes.saveAndFlush(new Solicitacao(pedido, chamada.quem(), motivo,
                agora.truncatedTo(ChronoUnit.MICROS), prazo.truncatedTo(ChronoUnit.MICROS)));
        historico.registra(chamada.etapa(Evento.AGUARDANDO, motivo, nova.id()));
        return Resposta.solicitacao(nova, Solicitacao.AGUARDANDO, motivo + ". Uma pessoa precisa aprovar no painel. Nada foi pago ainda.");
    }

    private Resposta nega(Chamada chamada, String motivo) {
        historico.registra(chamada.etapa(Evento.NEGADO, motivo));
        return Resposta.negado(motivo);
    }

    private static Resposta concluido(PedidoDeReembolso pedido) {
        return Resposta.concluido(feito(pedido.valor(), pedido.pedido()));
    }

    static String feito(BigDecimal valor, long pedido) {
        return "Reembolso de " + euros(valor) + " do pedido " + pedido + " feito.";
    }

    private Instant comecoDoDia(Instant agora) {
        return ZonedDateTime.ofInstant(agora, regras.fuso()).toLocalDate().atStartOfDay(regras.fuso()).toInstant();
    }
}
