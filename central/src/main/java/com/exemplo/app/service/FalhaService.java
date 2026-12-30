package com.exemplo.app.service;

import com.exemplo.app.model.Chamada;
import com.exemplo.app.model.EntradaInvalida;
import com.exemplo.app.model.Etapa;
import com.exemplo.app.model.Evento;
import com.exemplo.app.model.Ferramenta;
import com.exemplo.app.model.Quem;
import com.exemplo.app.model.Resposta;
import com.exemplo.app.model.Solicitacao;
import com.exemplo.app.repository.SolicitacaoRepository;
import jakarta.annotation.PreDestroy;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A ação que o banco desfez também deixa rastro: uma linha "falhou", em outra transação. Quem espera a resposta não paga por isso:
 * a gravação corre à parte, e com o banco parado fica só o log.
 */
@Service
public class FalhaService {

    private static final Logger LOG = LoggerFactory.getLogger(FalhaService.class);
    private static final int AO_MESMO_TEMPO = 4;
    private static final int NA_FILA = 1000;
    private static final long ESPERA_MS = 1000;
    private static final int TEXTO_MAXIMO = 100;
    // Não diz que nada aconteceu: se a conexão caiu bem na hora de gravar, ninguém sabe.
    private static final String MOTIVO = "o sistema falhou antes de confirmar, e a resposta foi: tente de novo";

    private final HistoricoService historico;
    private final SolicitacaoRepository solicitacoes;
    private final TransactionTemplate transacao;
    private final Clock relogio;
    private final ThreadPoolExecutor fila = new ThreadPoolExecutor(AO_MESMO_TEMPO, AO_MESMO_TEMPO, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(NA_FILA));

    FalhaService(HistoricoService historico, SolicitacaoRepository solicitacoes, TransactionTemplate transacao, Clock relogio) {
        this.historico = historico;
        this.solicitacoes = solicitacoes;
        this.transacao = transacao;
        this.relogio = relogio;
    }

    /** Faz a chamada numa transação. Só depois de desfeita se guarda a falha: dentro dela, a linha se perderia junto. */
    Resposta vigia(Quem quem, String ferramenta, Map<String, Object> campos, Supplier<Resposta> chamada) {
        try {
            return transacao.execute(t -> chamada.get());
        } catch (DataAccessException | TransactionException e) {
            daChamada(quem, ferramenta, campos, e);
            throw e;
        }
    }

    /** A chamada de uma IA. O reembolso usa o id de sempre, para a repetição se juntar à falha. */
    private void daChamada(Quem quem, String ferramenta, Map<String, Object> campos, Exception erro) {
        UUID id = UUID.randomUUID();
        if (Ferramenta.REEMBOLSAR_PEDIDO.nome().equals(ferramenta)) {
            try {
                id = ReembolsoService.idNoHistorico(quem.pessoa(), Entrada.reembolso(campos).idChamada());
            } catch (EntradaInvalida e) {
                LOG.debug("Sem dados válidos, a falha fica com um id só dela", e);
            }
        }
        Chamada chamada = new Chamada(id, quem, Texto.curto(ferramenta, ChamadaService.NOME_MAXIMO), Entrada.paraHistorico(campos));
        guarda(() -> chamada.etapa(Evento.FALHOU, MOTIVO), erro);
    }

    /**
     * Aprovar ou negar. Como a tentativa sem permissão, fica fora do caminho da solicitação: a falha pode ter vindo antes de se conferir
     * se esta pessoa podia. {@code solicitacao} vem do endereço e pode não ser um id.
     */
    public void daSolicitacao(Quem quem, String acao, String solicitacao, Exception erro) {
        guarda(() -> {
            Map<String, String> parametros = new LinkedHashMap<>();
            if (Entrada.ehSolicitacao(solicitacao)) {
                solicitacoes.findById(UUID.fromString(solicitacao)).map(Solicitacao::parametros).ifPresent(parametros::putAll);
            }
            parametros.put("solicitacao", Texto.curto(solicitacao, TEXTO_MAXIMO));
            return new Chamada(UUID.randomUUID(), quem, Ferramenta.REEMBOLSAR_PEDIDO.nome(), parametros).etapa(Evento.FALHOU, acao + ": " + MOTIVO);
        }, erro);
    }

    /** Bloquear ou desbloquear. Só entram os parâmetros que chegaram a ser lidos. */
    public void doBloqueio(Quem quem, String acao, Map<String, String> parametros, Exception erro) {
        Map<String, String> limpos = new LinkedHashMap<>();
        parametros.forEach((campo, valor) -> limpos.put(campo, Texto.curto(valor, TEXTO_MAXIMO)));
        guarda(() -> new Chamada(UUID.randomUUID(), quem, null, limpos).etapa(Evento.FALHOU, acao + ": " + MOTIVO), erro);
    }

    private void guarda(Supplier<Etapa> etapa, Exception erro) {
        Instant quando = relogio.instant();
        try {
            Future<?> gravacao = fila.submit(() -> grava(etapa, quando));
            // Com o banco no ar leva milésimos, e quem abrir o histórico já a encontra. Sem ele, o prazo de 5 segundos já foi quase todo.
            if (bancoRespondeu(erro)) {
                gravacao.get(ESPERA_MS, TimeUnit.MILLISECONDS);
            }
        } catch (RejectedExecutionException e) {
            LOG.error("Falhas demais ao mesmo tempo: uma não entrou no histórico", e);
        } catch (TimeoutException | ExecutionException e) {
            LOG.warn("A resposta saiu antes de a falha entrar no histórico", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void grava(Supplier<Etapa> etapa, Instant quando) {
        try {
            transacao.executeWithoutResult(t -> historico.registraFalha(etapa.get(), quando));
        } catch (RuntimeException e) {
            LOG.error("Uma falha não entrou no histórico", e);
        }
    }

    /** O banco recusou com um código dele. Os que começam com 08 são de conexão perdida, e sem código nem conexão houve. */
    private static boolean bancoRespondeu(Throwable erro) {
        for (Throwable causa = erro; causa != null; causa = causa.getCause()) {
            if (causa instanceof SQLException sql) {
                return sql.getSQLState() != null && !sql.getSQLState().startsWith("08");
            }
        }
        return false;
    }

    @PreDestroy
    void termina() throws InterruptedException {
        fila.shutdown();
        if (!fila.awaitTermination(5, TimeUnit.SECONDS)) {
            LOG.error("A central parou com {} falhas fora do histórico", fila.shutdownNow().size());
        }
    }
}
