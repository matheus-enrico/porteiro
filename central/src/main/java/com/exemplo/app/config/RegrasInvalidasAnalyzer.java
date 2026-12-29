package com.exemplo.app.config;

import com.exemplo.app.model.RegrasInvalidas;
import org.springframework.boot.diagnostics.AbstractFailureAnalyzer;
import org.springframework.boot.diagnostics.FailureAnalysis;

/** Troca a pilha de erros do Spring por uma frase que diz o que corrigir no arquivo. */
class RegrasInvalidasAnalyzer extends AbstractFailureAnalyzer<RegrasInvalidas> {

    @Override
    protected FailureAnalysis analyze(Throwable falha, RegrasInvalidas causa) {
        return new FailureAnalysis("As regras não valem. " + causa.getMessage(), "Corrija o arquivo e inicie de novo.", causa);
    }
}
