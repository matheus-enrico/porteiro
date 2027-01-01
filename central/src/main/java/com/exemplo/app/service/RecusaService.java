package com.exemplo.app.service;

import com.exemplo.app.model.EntradaInvalida;
import com.exemplo.app.model.Etapa;
import com.exemplo.app.model.Evento;
import com.exemplo.app.model.Quem;
import com.exemplo.app.model.Recusas;
import com.exemplo.app.repository.RecusaRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Crachá recusado e chamadas demais. A primeira de cada origem no minuto entra no histórico na hora, e as outras viram uma linha só. */
@Service
public class RecusaService {

    // As do fim do minuto ainda estão a caminho quando ele fecha: a entrada manda as dela a cada 4 segundos.
    private static final Duration FOLGA = Duration.ofSeconds(15);
    /** Por quanto tempo um envio repetido ainda é reconhecido. */
    private static final Duration LEMBRA_ENVIOS = Duration.ofDays(7);
    // O último instante que o banco guarda (microssegundos): a linha fica depois das chamadas do mesmo minuto, e não no meio delas.
    private static final Duration FIM_DO_MINUTO = Duration.ofMinutes(1).minus(1, ChronoUnit.MICROS);
    private static final int MOTIVO_MAXIMO = 300;

    private final RecusaRepository recusas;
    private final HistoricoService historico;
    private final Clock relogio;

    RecusaService(RecusaRepository recusas, HistoricoService historico, Clock relogio) {
        this.recusas = recusas;
        this.historico = historico;
        this.relogio = relogio;
    }

    /** O que a própria central recusou. {@code quem} é nulo quando o crachá não vale: ali, nem o nome escrito nele é confiável. */
    @Transactional
    public void conta(String motivo, String endereco, Quem quem) {
        soma(new Recusas(esteMinuto(), motivo, endereco, quem == null ? null : quem.pessoa(), quem == null ? null : quem.ia(), 1));
    }

    /** O que a entrada recusou. O mesmo envio, mandado de novo porque a resposta se perdeu, não soma outra vez. */
    @Transactional
    public void recebe(UUID envio, List<Recusas> lidas) {
        Instant limite = esteMinuto().plus(1, ChronoUnit.MINUTES);
        if (lidas.stream().anyMatch(r -> r.minuto().isAfter(limite))) {
            throw new EntradaInvalida("o minuto de uma recusa ainda não chegou");
        }
        if (recusas.envioNovo(envio, relogio.instant())) {
            // Sempre na mesma ordem: dois envios juntos não travam um ao outro.
            lidas.stream().sorted(Comparator.comparing(Recusas::minuto).thenComparing(Recusas::motivo).thenComparing(Recusas::origem)
                    .thenComparing(r -> String.valueOf(r.pessoa())).thenComparing(r -> String.valueOf(r.ia()))).forEach(this::soma);
        }
    }

    private void soma(Recusas r) {
        // Muita gente sai pelo mesmo endereço, e a recusa de uma pessoa não pode ser somada à de outra: por isso ela faz parte da origem.
        String origem = r.pessoa() == null ? r.origem() : r.origem() + " com " + r.pessoa() + " e " + r.ia();
        Recusas completa = new Recusas(r.minuto().truncatedTo(ChronoUnit.MINUTES), Texto.curto(r.motivo(), MOTIVO_MAXIMO), origem, r.pessoa(), r.ia(),
                r.quantidade());
        if (recusas.soma(completa) == completa.quantidade()) {
            registra(completa, "", 1);
        }
    }

    @Scheduled(fixedDelay = 10_000)
    @Transactional
    public void fechaMinutos() {
        for (Recusas r : recusas.fecha(relogio.instant().minus(FOLGA).truncatedTo(ChronoUnit.MINUTES))) {
            if (r.quantidade() > 1) {
                registra(r, ": repetidas no mesmo minuto", r.quantidade() - 1);
            }
        }
    }

    @Scheduled(fixedDelay = 3_600_000)
    @Transactional
    public void esqueceEnviosAntigos() {
        recusas.esqueceEnvios(relogio.instant().minus(LEMBRA_ENVIOS));
    }

    /** A contagem pode chegar muito depois, se a central esteve parada: a linha diz a hora em que as recusas aconteceram. */
    private void registra(Recusas r, String fim, int quantidade) {
        Instant quando = r.minuto().isBefore(esteMinuto()) ? r.minuto().plus(FIM_DO_MINUTO) : relogio.instant();
        Quem quem = r.pessoa() == null ? null : new Quem(r.pessoa(), r.pessoa(), List.of(), r.ia());
        historico.registraRecusa(new Etapa(null, null, null, quem, null, Map.of(), Evento.NEGADO, r.motivo() + ", vindo de " + r.origem() + fim, List.of()),
                quando, quantidade);
    }

    private Instant esteMinuto() {
        return relogio.instant().truncatedTo(ChronoUnit.MINUTES);
    }
}
