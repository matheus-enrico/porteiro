package com.exemplo.app.service;

import com.exemplo.app.model.Chamada;
import com.exemplo.app.model.Evento;
import com.exemplo.app.model.Ferramenta;
import com.exemplo.app.model.Pedido;
import com.exemplo.app.model.Quem;
import com.exemplo.app.model.Regras;
import com.exemplo.app.model.Resolucao;
import com.exemplo.app.model.Resolucao.Tipo;
import com.exemplo.app.model.Solicitacao;
import com.exemplo.app.repository.SolicitacaoRepository;
import com.exemplo.app.repository.TravaRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Uma pessoa resolve a solicitação de outra. Aprovar confere tudo de novo, com as regras de agora, e paga na mesma transação:
 * ou entram a decisão, o pagamento e o resultado, ou não entra nada.
 */
@Service
public class AprovacaoService {

    private static final String TELA = "aprovacoes";

    private final TravaRepository travas;
    private final AcessoService acesso;
    private final LojaService loja;
    private final SolicitacaoRepository solicitacoes;
    private final HistoricoService historico;
    private final Regras regras;
    private final Clock relogio;

    AprovacaoService(TravaRepository travas, AcessoService acesso, LojaService loja, SolicitacaoRepository solicitacoes,
            HistoricoService historico, Regras regras, Clock relogio) {
        this.travas = travas;
        this.acesso = acesso;
        this.loja = loja;
        this.solicitacoes = solicitacoes;
        this.historico = historico;
        this.regras = regras;
        this.relogio = relogio;
    }

    /** Uma solicitação aberta e travada, com quem a está resolvendo. */
    private record Aberta(Solicitacao solicitacao, Pedido pedido, Quem quem, Instant agora) {

        /** A linha é de quem resolveu, mas fica no caminho da chamada da IA. */
        Chamada doPainel() {
            Chamada criou = SolicitacaoService.chamadaQueCriou(solicitacao);
            return new Chamada(criou.id(), quem, criou.ferramenta(), criou.parametros());
        }
    }

    @Transactional
    public Resolucao aprova(Quem quem, UUID id) {
        return comAberta(quem, id, this::confereEPaga);
    }

    @Transactional
    public Resolucao nega(Quem quem, UUID id, String motivo) {
        return comAberta(quem, id, aberta -> {
            // Só aqui: quem não pode negar recebe a recusa, e não um conselho sobre o motivo.
            String escrito = Entrada.motivoDeQuemNega(motivo);
            Solicitacao s = aberta.solicitacao();
            s.encerra(Solicitacao.NEGADA, quem.pessoa(), aberta.agora());
            historico.registra(aberta.doPainel().etapa(Evento.NEGADO, escrito == null ? "Negado no painel" : "Negado no painel: " + escrito, s.id()));
            return new Resolucao(Tipo.FEITA, Solicitacao.NEGADA, "Solicitação de " + Texto.euros(s.valor()) + " negada. Nada foi pago.");
        });
    }

    /** Trava na mesma ordem das chamadas das IAs, e só então olha: o que se leu antes da trava pode já não valer. */
    private Resolucao comAberta(Quem quem, UUID id, Function<Aberta, Resolucao> acao) {
        travas.acao();
        // De novo, agora com a trava: o bloqueio pode ter entrado depois da conferência da porta.
        acesso.exigePessoaLivre(quem);
        acesso.exigeTela(quem, TELA);
        historico.lembra(quem);
        Optional<SolicitacaoRepository.Donos> donos = solicitacoes.donos(id);
        if (donos.isEmpty()) {
            return new Resolucao(Tipo.NAO_ENCONTRADA, null, "Solicitação não encontrada.");
        }
        travas.pessoa(donos.get().getPessoa());
        Pedido pedido = loja.segura(donos.get().getPedido()).orElseThrow();
        Solicitacao s = solicitacoes.trava(id).orElseThrow();
        Instant agora = relogio.instant();
        String situacao = s.situacaoEm(agora);
        if (!Solicitacao.AGUARDANDO.equals(situacao)) {
            return new Resolucao(Tipo.RECUSADA, situacao, jaEncerrada(situacao));
        }
        if (s.pessoa().equals(quem.pessoa())) {
            return semPermissao(quem, s, "Ninguém resolve a própria solicitação.");
        }
        Optional<Regras.Reembolso> regra = regras.reembolsoDe(s.equipe());
        if (regra.isPresent() && !quem.equipe().equals(Optional.of(regra.get().aprovadores()))) {
            return semPermissao(quem, s, "Sua equipe não aprova os reembolsos da equipe " + s.equipe() + ".");
        }
        return acao.apply(new Aberta(s, pedido, quem, agora));
    }

    private Resolucao confereEPaga(Aberta aberta) {
        Solicitacao s = aberta.solicitacao();
        Optional<String> impede = impede(aberta);
        if (impede.isPresent()) {
            // Sem o nome de ninguém: quem negou foi a regra. A linha do histórico diz quem estava aprovando.
            s.encerra(Solicitacao.NEGADA, null, aberta.agora());
            historico.registra(aberta.doPainel().etapa(Evento.NEGADO, "Conferido de novo ao aprovar: " + impede.get(), s.id()));
            return new Resolucao(Tipo.RECUSADA, Solicitacao.NEGADA, "Não pode mais ser aprovada: " + impede.get() + ". Nada foi pago.");
        }
        historico.registra(aberta.doPainel().etapa(Evento.APROVADO, "Regras, limites e bloqueios conferidos de novo", s.id()));
        loja.paga(s, aberta.agora());
        s.encerra(Solicitacao.CONCLUIDA, aberta.quem().pessoa(), aberta.agora());
        historico.registra(SolicitacaoService.chamadaQueCriou(s).etapa(Evento.CONCLUIDO, "Pago uma vez", s.id()));
        return new Resolucao(Tipo.FEITA, Solicitacao.CONCLUIDA, ReembolsoService.feito(s.valor(), s.pedido()));
    }

    /** O que mudou desde o pedido e não deixa pagar. Soma só o que já foi pago: outra solicitação aberta pode nunca ser aprovada. */
    private Optional<String> impede(Aberta aberta) {
        Solicitacao s = aberta.solicitacao();
        return acesso.bloqueioDeQuemPediu(s.quemPediu(), Ferramenta.REEMBOLSAR_PEDIDO.nome())
                .or(() -> regras.recusa(s.quemPediu(), Ferramenta.REEMBOLSAR_PEDIDO))
                .or(() -> ReembolsoService.naoCabe(loja.reembolsado(s.pedido()).add(s.valor()), aberta.pedido(), regras.reembolsoDe(s.equipe()).orElseThrow()));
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
            case Solicitacao.CONCLUIDA -> "Esta solicitação já foi concluída, e o reembolso foi pago uma vez só.";
            default -> "Esta solicitação já foi " + situacao + ". Nada foi pago.";
        };
    }
}
