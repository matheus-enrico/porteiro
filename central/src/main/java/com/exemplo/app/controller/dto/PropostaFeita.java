package com.exemplo.app.controller.dto;

import com.exemplo.app.model.Mudanca;
import com.exemplo.app.service.PropostaService;
import java.util.List;
import java.util.UUID;

/** Como a proposta ficou depois de propor, aprovar, negar ou retirar. */
public record PropostaFeita(UUID id, String situacao, String mensagem, List<Mudanca> mudancas) {

    public static PropostaFeita de(PropostaService.Feita f) {
        return new PropostaFeita(f.id(), f.situacao(), f.mensagem(), f.mudancas());
    }
}
