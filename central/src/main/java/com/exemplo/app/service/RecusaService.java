package com.exemplo.app.service;

import com.exemplo.app.model.Etapa;
import com.exemplo.app.model.Evento;
import com.exemplo.app.model.Quem;
import com.exemplo.app.repository.RecusaRepository;
import com.exemplo.app.repository.RecusaRepository.Recusa;
import java.time.Clock;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Crachá recusado e chamadas demais. A primeira de cada origem no minuto entra no histórico na hora, e as outras viram uma linha só. */
@Service
public class RecusaService {

    // Uma recusa que começou no fim do minuto ainda pode estar gravando quando ele fecha.
    private static final Duration FOLGA = Duration.ofSeconds(5);

    private final RecusaRepository recusas;
    private final HistoricoService historico;
    private final Clock relogio;

    RecusaService(RecusaRepository recusas, HistoricoService historico, Clock relogio) {
        this.recusas = recusas;
        this.historico = historico;
        this.relogio = relogio;
    }

    /**
     * {@code quem} é nulo quando o crachá não vale: ali, nem o nome escrito nele é confiável. Quando vale, faz parte da origem:
     * muita gente sai pelo mesmo endereço, e a recusa de uma pessoa não pode ser somada à de outra.
     */
    @Transactional
    public void conta(String motivo, String endereco, Quem quem) {
        String origem = quem == null ? endereco : endereco + " com " + quem.pessoa() + " e " + quem.ia();
        Recusa recusa = new Recusa(motivo, origem, quem == null ? null : quem.pessoa(), quem == null ? null : quem.ia());
        if (recusas.soma(recusa, relogio.instant().truncatedTo(ChronoUnit.MINUTES)) == 1) {
            historico.registra(etapa(quem, motivo + ", vindo de " + origem));
        }
    }

    @Scheduled(fixedDelay = 10_000)
    @Transactional
    public void fechaMinutos() {
        for (RecusaRepository.Contagem c : recusas.fecha(relogio.instant().minus(FOLGA).truncatedTo(ChronoUnit.MINUTES))) {
            if (c.quantidade() > 1) {
                Recusa r = c.recusa();
                Quem quem = r.pessoa() == null ? null : new Quem(r.pessoa(), r.pessoa(), List.of(), r.ia());
                historico.registra(etapa(quem, r.motivo() + ", vindo de " + r.origem() + ": repetidas no mesmo minuto"), c.quantidade() - 1);
            }
        }
    }

    private static Etapa etapa(Quem quem, String motivo) {
        return new Etapa(null, null, null, quem, null, Map.of(), Evento.NEGADO, motivo);
    }
}
