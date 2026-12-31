package com.exemplo.app.model;

import java.time.Instant;
import java.util.List;

/** Regras que valem ou já valeram, com quem as mudou. As pessoas vêm com o nome de mostrar, e são nulas quando a mudança veio do arquivo. */
public record VersaoDasRegras(long numero, String resumo, String conteudo, String origem, String propostaPor, String aprovadaPor, String motivo,
        List<Mudanca> mudancas, Instant desde) {
}
