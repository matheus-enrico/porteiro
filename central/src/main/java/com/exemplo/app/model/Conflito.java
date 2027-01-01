package com.exemplo.app.model;

import java.util.Map;

/** O pedido é válido, mas não cabe na situação de agora. A mensagem diz por quê, e {@code detalhes}, o mesmo para outro programa ler. */
public class Conflito extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final transient Map<String, String> detalhes;

    public Conflito(String mensagem) {
        this(mensagem, Map.of());
    }

    public Conflito(String mensagem, Map<String, String> detalhes) {
        super(mensagem);
        this.detalhes = detalhes;
    }

    public Map<String, String> detalhes() {
        return detalhes;
    }
}
