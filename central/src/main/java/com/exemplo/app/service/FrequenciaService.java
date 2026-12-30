package com.exemplo.app.service;

import com.exemplo.app.model.Quem;
import com.exemplo.app.model.Regras;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/** Quantas chamadas cada pessoa fez com cada IA no último minuto. Fica na memória, para o excesso ser barrado sem tocar no banco. */
@Service
public class FrequenciaService {

    private static final Duration JANELA = Duration.ofMinutes(1);

    private record Chave(String pessoa, String ia, boolean ferramenta) {
    }

    private final Map<Chave, Deque<Instant>> recentes = new ConcurrentHashMap<>();
    private final Regras regras;
    private final Clock relogio;

    FrequenciaService(Regras regras, Clock relogio) {
        this.regras = regras;
        this.relogio = relogio;
    }

    /**
     * Conta a chamada, ou diz quanto falta para poder de novo. O uso de ferramenta tem a sua conta, e o resto do protocolo
     * (entrar, listar) tem outra igual: senão, só conectar já gastaria parte do limite.
     */
    public Optional<Duration> espera(Quem quem, boolean ferramenta) {
        Instant agora = relogio.instant();
        Duration[] falta = new Duration[1];
        recentes.compute(new Chave(quem.pessoa(), quem.ia(), ferramenta), (chave, antigas) -> {
            Deque<Instant> feitas = antigas == null ? new ArrayDeque<>() : antigas;
            esquece(feitas, agora);
            if (feitas.size() < regras.chamadasPorMinuto()) {
                feitas.addLast(agora);
            } else {
                falta[0] = Duration.between(agora, feitas.getFirst().plus(JANELA));
            }
            return feitas;
        });
        return Optional.ofNullable(falta[0]);
    }

    @Scheduled(fixedDelay = 60_000)
    void limpa() {
        Instant agora = relogio.instant();
        recentes.keySet().forEach(chave -> recentes.computeIfPresent(chave, (c, feitas) -> {
            esquece(feitas, agora);
            return feitas.isEmpty() ? null : feitas;
        }));
    }

    private static void esquece(Deque<Instant> feitas, Instant agora) {
        while (!feitas.isEmpty() && !feitas.getFirst().plus(JANELA).isAfter(agora)) {
            feitas.removeFirst();
        }
    }
}
