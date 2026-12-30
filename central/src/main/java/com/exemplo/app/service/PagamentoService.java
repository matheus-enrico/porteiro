package com.exemplo.app.service;

import com.exemplo.app.client.SalaDeReembolsos;
import com.exemplo.app.client.SalaDeReembolsos.Vaga;
import com.exemplo.app.model.Ferramenta;
import com.exemplo.app.model.Pagamento;
import com.exemplo.app.model.Pagamento.Situacao;
import com.exemplo.app.model.Prazo;
import com.exemplo.app.model.Quem;
import com.exemplo.app.repository.PagamentoRepository;
import com.exemplo.app.repository.TravaRepository;
import com.exemplo.app.service.ResultadoService.Fim;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Fala com a sala-reembolsos sobre um pagamento já decidido e gravado: manda pagar uma vez e, se ela não respondeu, manda encerrar
 * até saber. Quem fala segura a linha do pagamento: ninguém encerra um que está sendo pago.
 */
@Service
public class PagamentoService {

    /** Antes disto, quem mandou ainda pode estar esperando a sala. */
    static final Duration EM_CURSO = Duration.ofSeconds(5);

    private static final Logger LOG = LoggerFactory.getLogger(PagamentoService.class);
    /** Com menos que isto, a sala pagaria e a resposta não chegaria a tempo. */
    private static final Duration O_MINIMO = Duration.ofMillis(300);
    private static final int POR_VEZ = 100;
    private static final int FALHAS_ATE_DESISTIR = 3;

    private final TravaRepository travas;
    private final AcessoService acesso;
    private final PagamentoRepository pagamentos;
    private final SalaDeReembolsos sala;
    private final ResultadoService resultados;
    private final TransactionTemplate transacao;
    private final Clock relogio;

    PagamentoService(TravaRepository travas, AcessoService acesso, PagamentoRepository pagamentos, SalaDeReembolsos sala, ResultadoService resultados,
            TransactionTemplate transacao, Clock relogio) {
        this.travas = travas;
        this.acesso = acesso;
        this.pagamentos = pagamentos;
        this.sala = sala;
        this.resultados = resultados;
        this.transacao = transacao;
        this.relogio = relogio;
    }

    /** O id da chamada no histórico sai do id único: quando a IA repete, as linhas novas se juntam às da primeira vez. */
    static UUID idNoHistorico(String pessoa, String idChamada) {
        return UUID.nameUUIDFromBytes((pessoa + "\n" + idChamada).getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Fora de transação: a decisão já tem de estar gravada. Dentro da que se abre aqui, ninguém consegue bloquear: ou o bloqueio
     * entrou antes e nada sai, ou espera a sala responder.
     */
    Fim paga(Pagamento p, Optional<Quem> quemAprovou, Prazo prazo) {
        try (Vaga vaga = sala.vaga(prazo).orElse(null)) {
            return transacao.execute(t -> {
                travas.acao();
                if (pagamentos.seguraEmAndamento(p.id()).isEmpty()) {
                    return comoEsta(p.id());
                }
                Optional<String> impede = acesso.bloqueioDeQuemPediu(p.quemPediu(), Ferramenta.REEMBOLSAR_PEDIDO.nome())
                        .or(() -> quemAprovou.flatMap(acesso::bloqueioDaPessoa))
                        .or(() -> vaga == null || prazo.resta().compareTo(O_MINIMO) < 0 ? Optional.of("a sala de reembolsos está cheia") : Optional.empty());
                return impede.map(porque -> resultados.naoPago(p, porque)).orElseGet(() -> resultados.anota(p, vaga.paga(p, prazo)));
            });
        }
    }

    /** Pergunta de um jeito que decide: ou a sala já pagou, ou este id nunca mais é pago. */
    Fim esclarece(UUID id, Prazo prazo) {
        try (Vaga vaga = sala.vaga(prazo).orElse(null)) {
            if (vaga == null) {
                return Fim.SEM_RESPOSTA;
            }
            return transacao.execute(t -> {
                travas.acao();
                return pagamentos.seguraEmAndamento(id).map(p -> resultados.anota(p, vaga.encerra(id, prazo))).orElseGet(() -> comoEsta(id));
            });
        }
    }

    /** Também o que ficou no meio quando a central parou. */
    @Scheduled(fixedDelay = 10_000)
    public void esclareceOsSemResposta() {
        int falhas = 0;
        for (UUID id : pagamentos.semResposta(relogio.instant().minus(EM_CURSO), POR_VEZ)) {
            if (esclarece(id, Prazo.de(ChamadaService.PRAZO)).situacao() == Situacao.EM_ANDAMENTO) {
                falhas++;
            }
            if (falhas == FALHAS_ATE_DESISTIR) {
                LOG.warn("A sala-reembolsos não responde: os pagamentos sem resposta ficam para a próxima vez");
                return;
            }
        }
    }

    private Fim comoEsta(UUID id) {
        Situacao situacao = pagamentos.situacao(id);
        return new Fim(situacao, situacao == Situacao.NAO_PAGO ? "a sala encerrou este pagamento" : null);
    }
}
