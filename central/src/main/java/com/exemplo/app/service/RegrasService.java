package com.exemplo.app.service;

import com.exemplo.app.model.Regras;
import com.exemplo.app.model.RegrasInvalidas;
import com.exemplo.app.repository.RegrasRepository;
import com.exemplo.app.repository.TravaRepository;
import java.util.Optional;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * As regras que valem agora. Pergunta ao banco a cada vez qual é a versão, e só guarda na memória o conteúdo dela, que nunca muda. Numa
 * transação que segura a trava das ações, a primeira leitura vale até o fim: uma decisão nunca usa duas versões. Antes da trava nada
 * fica guardado, porque as regras ainda podem mudar enquanto se espera por ela.
 */
@Service
public class RegrasService {

    /** {@code numero} é o da versão, e diz a quem propõe de que regras ele partiu. */
    record Valendo(long numero, Regras regras) {
    }

    private record NestaTransacao(Valendo valendo) implements TransactionSynchronization {
    }

    private final RegrasRepository versoes;
    private volatile Valendo ultima;

    RegrasService(RegrasRepository versoes) {
        this.versoes = versoes;
    }

    /** Quem precisa de mais de uma coisa das regras guarda o que veio daqui, em vez de perguntar de novo. */
    public Regras agora() {
        return valendo().regras();
    }

    Valendo valendo() {
        if (!TravaRepository.segura()) {
            return le();
        }
        return daTransacao().orElseGet(() -> {
            Valendo lida = le();
            passaAValer(lida);
            return lida;
        });
    }

    /** Daqui até o fim desta transação, as regras são estas. Quem as muda também chama, depois de gravar a versão nova. */
    void passaAValer(Valendo nova) {
        TransactionSynchronizationManager.registerSynchronization(new NestaTransacao(nova));
    }

    private static Optional<Valendo> daTransacao() {
        return TransactionSynchronizationManager.getSynchronizations().stream().filter(NestaTransacao.class::isInstance)
                .map(s -> ((NestaTransacao) s).valendo()).reduce((antes, depois) -> depois);
    }

    /** Sem saber que regras valem, nada se decide: o erro é o mesmo do banco fora do ar. */
    private Valendo le() {
        long numero = versoes.numeroAtual().orElseThrow(() -> new DataRetrievalFailureException("não há nenhuma versão das regras no banco"));
        Valendo guardada = ultima;
        if (guardada != null && guardada.numero() == numero) {
            return guardada;
        }
        try {
            Valendo lida = new Valendo(numero, LeitorDeRegras.le(versoes.conteudo(numero)));
            ultima = lida;
            return lida;
        } catch (RegrasInvalidas e) {
            throw new DataRetrievalFailureException("a versão " + numero + " das regras não serve para este programa", e);
        }
    }
}
