package com.exemplo.app.controller.dto;

import com.exemplo.app.model.Mudanca;
import com.exemplo.app.model.VersaoDasRegras;
import java.time.Instant;
import java.util.List;

/** {@code origem} é arquivo ou tela. Do arquivo, não há quem propôs nem quem aprovou. O motivo é o texto de quem propôs, não conferido. */
public record VersaoDaTela(long numero, String resumo, String origem, String propostaPor, String aprovadaPor, String motivo, List<Mudanca> mudancas,
        Instant desde) {

    public static VersaoDaTela de(VersaoDasRegras v) {
        return new VersaoDaTela(v.numero(), v.resumo(), v.origem(), v.propostaPor(), v.aprovadaPor(), v.motivo(), v.mudancas(), v.desde());
    }
}
