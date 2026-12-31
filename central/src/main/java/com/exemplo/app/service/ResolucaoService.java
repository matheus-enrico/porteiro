package com.exemplo.app.service;

import com.exemplo.app.model.Chamada;
import com.exemplo.app.model.Evento;
import com.exemplo.app.model.Ferramenta;
import com.exemplo.app.model.Pagamento;
import com.exemplo.app.model.Quem;
import com.exemplo.app.model.Resolucao;
import com.exemplo.app.model.Resolucao.Tipo;
import com.exemplo.app.model.Solicitacao;
import com.exemplo.app.repository.PagamentoRepository;
import com.exemplo.app.repository.SolicitacaoRepository;
import com.exemplo.app.repository.TravaRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Confere quem resolve e o que se resolve, com tudo travado, e grava a decisão. Cada método é uma transação. */
@Service
@Transactional
class ResolucaoService {

    private static final String TELA = "aprovacoes";

    private final TravaRepository travas;
    private final AcessoService acesso;
    private final LimiteService limites;
    private final SolicitacaoRepository solicitacoes;
    private final PagamentoRepository pagamentos;
    private final HistoricoService historico;
    private final Clock relogio;

    ResolucaoService(TravaRepository travas, AcessoService acesso, LimiteService limites, SolicitacaoRepository solicitacoes,
            PagamentoRepository pagamentos, HistoricoService historico, Clock relogio) {
        this.travas = travas;
        this.acesso = acesso;
        this.limites = limites;
        this.solicitacoes = solicitacoes;
        this.pagamentos = pagamentos;
        this.historico = historico;
        this.relogio = relogio;
    }

    /** Uma solicitação aberta e travada, com quem a está resolvendo. */
    private record Aberta(Solicitacao solicitacao, Quem quem, Instant agora) {

        /** A linha é de quem resolveu, mas fica no caminho da chamada da IA. */
        Chamada doPainel() {
            Chamada criou = SolicitacaoService.chamadaQueCriou(solicitacao);
            return new Chamada(criou.id(), quem, criou.ferramenta(), criou.parametros());
        }
    }

    /** Ou a resposta, ou o que falta fazer. */
    record Passo(Resolucao resposta, Long pedido, Pagamento pagamento) {

        static Passo fim(Resolucao resposta) {
            return new Passo(resposta, null, null);
        }
    }

    /** Só confere se esta pessoa pode aprovar esta solicitação agora. Se pode, devolve o pedido dela. */
    Passo confere(Quem quem, UUID id) {
        return comAberta(quem, id, aberta -> new Passo(null, aberta.solicitacao().pedido(), null));
    }

    /** Confere tudo outra vez, com as regras de agora. Se nada impede, a solicitação fica aprovada, e o pagamento, por mandar. */
    Passo aprova(Quem quem, UUID id, Optional<BigDecimal> valorDoPedido) {
        return comAberta(quem, id, aberta -> decide(aberta, valorDoPedido));
    }

    Resolucao nega(Quem quem, UUID id, String motivo) {
        return comAberta(quem, id, aberta -> {
            // Só aqui: quem não pode negar recebe a recusa, e não um conselho sobre o motivo.
            String escrito = Entrada.motivoDeQuemNega(motivo);
            Solicitacao s = aberta.solicitacao();
            s.encerra(Solicitacao.NEGADA, quem.pessoa(), aberta.agora());
            historico.registra(aberta.doPainel().etapa(Evento.NEGADO, escrito == null ? "Negado no painel" : "Negado no painel: " + escrito, s.id()));
            return Passo.fim(new Resolucao(Tipo.FEITA, Solicitacao.NEGADA, "Solicitação de " + Texto.euros(s.valor()) + " negada. Nada foi pago."));
        }).resposta();
    }

    @Transactional(readOnly = true)
    String situacao(UUID id) {
        return solicitacoes.findById(id).orElseThrow().situacaoEm(relogio.instant());
    }

    /** Trava na mesma ordem das chamadas das IAs, e só então olha: o que se leu antes da trava pode já não valer. */
    private Passo comAberta(Quem quem, UUID id, Function<Aberta, Passo> acao) {
        travas.acao();
        // De novo, agora com a trava: o bloqueio pode ter entrado depois da conferência da porta.
        acesso.exigePessoaLivre(quem);
        acesso.exigeTela(quem, TELA);
        historico.lembra(quem);
        Optional<SolicitacaoRepository.Donos> donos = solicitacoes.donos(id);
        if (donos.isEmpty()) {
            return Passo.fim(new Resolucao(Tipo.NAO_ENCONTRADA, null, "Solicitação não encontrada."));
        }
        travas.pessoa(donos.get().getPessoa());
        travas.pedido(donos.get().getPedido());
        Solicitacao s = solicitacoes.trava(id).orElseThrow();
        Instant agora = relogio.instant().truncatedTo(ChronoUnit.MICROS);
        String situacao = s.situacaoEm(agora);
        if (!Solicitacao.AGUARDANDO.equals(situacao)) {
            return Passo.fim(new Resolucao(Tipo.RECUSADA, situacao, jaEncerrada(situacao)));
        }
        if (s.pessoa().equals(quem.pessoa())) {
            return Passo.fim(semPermissao(quem, s, "Ninguém resolve a própria solicitação."));
        }
        if (!acesso.aprovaOsDaEquipe(quem, s.equipe())) {
            return Passo.fim(semPermissao(quem, s, "Sua equipe não aprova os reembolsos da equipe " + s.equipe() + "."));
        }
        return acao.apply(new Aberta(s, quem, agora));
    }

    private Passo decide(Aberta aberta, Optional<BigDecimal> valorDoPedido) {
        Solicitacao s = aberta.solicitacao();
        Optional<String> impede = impede(aberta, valorDoPedido);
        if (impede.isPresent()) {
            // Sem o nome de ninguém: quem negou foi a regra. A linha do histórico diz quem estava aprovando.
            s.encerra(Solicitacao.NEGADA, null, aberta.agora());
            historico.registra(aberta.doPainel().etapa(Evento.NEGADO, "Conferido de novo ao aprovar: " + impede.get(), s.id()));
            return Passo.fim(new Resolucao(Tipo.RECUSADA, Solicitacao.NEGADA, "Não pode mais ser aprovada: " + impede.get() + ". Nada foi pago."));
        }
        Pagamento p = Pagamento.aprovado(s, valorDoPedido.orElseThrow(), aberta.agora());
        s.encerra(Solicitacao.APROVADA, aberta.quem().pessoa(), aberta.agora());
        pagamentos.inclui(p);
        historico.registra(aberta.doPainel().etapa(Evento.APROVADO, "Regras, limites e bloqueios conferidos de novo", p));
        return new Passo(null, null, p);
    }

    /** O que mudou desde o pedido e não deixa pagar. */
    private Optional<String> impede(Aberta aberta, Optional<BigDecimal> valorDoPedido) {
        Solicitacao s = aberta.solicitacao();
        return acesso.impedeQuemPediu(s.quemPediu(), Ferramenta.REEMBOLSAR_PEDIDO)
                .or(() -> valorDoPedido.isEmpty() ? Optional.of("pedido não encontrado") : limites.aoAprovar(s, valorDoPedido.get()));
    }

    /** A tentativa fica no histórico fora do caminho da solicitação, que continua aberta. */
    private Resolucao semPermissao(Quem quem, Solicitacao s, String motivo) {
        Map<String, String> parametros = new LinkedHashMap<>(s.parametros());
        parametros.put("solicitacao", s.id().toString());
        historico.registra(new Chamada(UUID.randomUUID(), quem, Ferramenta.REEMBOLSAR_PEDIDO.nome(), parametros).etapa(Evento.NEGADO, motivo));
        return new Resolucao(Tipo.SEM_PERMISSAO, Solicitacao.AGUARDANDO, motivo);
    }

    private static String jaEncerrada(String situacao) {
        return switch (situacao) {
            case Solicitacao.VENCIDA -> "Esta solicitação venceu. Nada foi pago.";
            case Solicitacao.APROVADA -> "Esta solicitação já foi aprovada. O pagamento ainda não foi confirmado.";
            case Solicitacao.CONCLUIDA -> "Esta solicitação já foi concluída, e o reembolso foi pago uma vez só.";
            default -> "Esta solicitação já foi " + situacao + ". Nada foi pago.";
        };
    }
}
