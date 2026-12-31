package com.exemplo.app.service;

import com.exemplo.app.model.Chamada;
import com.exemplo.app.model.EntradaInvalida;
import com.exemplo.app.model.Evento;
import com.exemplo.app.model.Ferramenta;
import com.exemplo.app.model.Quem;
import com.exemplo.app.model.Solicitacao;
import com.exemplo.app.model.SolicitacaoNaFila;
import com.exemplo.app.repository.FilaRepository;
import com.exemplo.app.repository.SolicitacaoRepository;
import com.exemplo.app.repository.TravaRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** As solicitações como fila: o que a tela mostra, e as que vencem sem ninguém responder. */
@Service
public class SolicitacaoService {

    private static final int POR_PAGINA = 50;
    private static final int PAGINA_MAXIMA = 10_000;
    private static final Duration ENCERRADAS_HA_POUCO = Duration.ofHours(24);

    /** {@code aguardando} e {@code total} são de todas as abertas que a pessoa vê, e não só das desta página. */
    public record Pagina(List<SolicitacaoNaFila> solicitacoes, boolean mais, int aguardando, BigDecimal total, Instant agora) {
    }

    private final AcessoService acesso;
    private final FilaRepository fila;
    private final SolicitacaoRepository solicitacoes;
    private final TravaRepository travas;
    private final HistoricoService historico;
    private final Clock relogio;

    SolicitacaoService(AcessoService acesso, FilaRepository fila, SolicitacaoRepository solicitacoes, TravaRepository travas, HistoricoService historico,
            Clock relogio) {
        this.acesso = acesso;
        this.fila = fila;
        this.solicitacoes = solicitacoes;
        this.travas = travas;
        this.historico = historico;
        this.relogio = relogio;
    }

    @Transactional(readOnly = true)
    public Pagina pagina(Quem quem, int numero) {
        if (numero < 1 || numero > PAGINA_MAXIMA) {
            throw new EntradaInvalida("pagina vai de 1 a " + PAGINA_MAXIMA);
        }
        List<String> deOutras = acesso.equipesQueOutraAprova(quem);
        Instant agora = relogio.instant();
        List<SolicitacaoNaFila> achadas = fila.pagina(deOutras, agora, agora.minus(ENCERRADAS_HA_POUCO), (numero - 1L) * POR_PAGINA, POR_PAGINA + 1);
        FilaRepository.Aguardando abertas = fila.aguardando(deOutras, agora);
        boolean mais = achadas.size() > POR_PAGINA;
        return new Pagina(mais ? achadas.subList(0, POR_PAGINA) : achadas, mais, abertas.quantas(), abertas.total(), agora);
    }

    /** Só escreve no histórico o que o prazo já decidiu: a vencida deixou de valer antes de esta rotina passar. */
    @Scheduled(fixedDelay = 10_000)
    @Transactional
    public void marcaVencidas() {
        travas.acao();
        for (Solicitacao s : solicitacoes.travaVencidas(relogio.instant())) {
            s.marcaVencida();
            long minutos = Duration.between(s.criadaEm(), s.venceEm()).toMinutes();
            historico.registra(chamadaQueCriou(s).etapa(Evento.VENCIDO, "Passaram " + minutos + " minutos sem resposta", s.id()));
        }
    }

    /** A chamada da IA que criou a solicitação: as linhas de depois se juntam às dela. */
    static Chamada chamadaQueCriou(Solicitacao s) {
        return new Chamada(PagamentoService.idNoHistorico(s.pessoa(), s.idChamada()), s.quemPediu(), Ferramenta.REEMBOLSAR_PEDIDO.nome(), s.parametros());
    }
}
