package com.exemplo.app.controller;

import com.exemplo.app.controller.dto.Eu;
import com.exemplo.app.model.Quem;
import com.exemplo.app.model.Regras;
import com.exemplo.app.service.AcessoService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class EuController {

    private final Regras regras;
    private final AcessoService acesso;

    EuController(Regras regras, AcessoService acesso) {
        this.regras = regras;
        this.acesso = acesso;
    }

    @GetMapping("/api/eu")
    Eu eu(@AuthenticationPrincipal Jwt cracha) {
        Quem quem = Cracha.quem(cracha);
        acesso.exigePessoaLivre(quem);
        String equipe = quem.equipe().orElse(null);
        return new Eu(quem.pessoa(), quem.nome(), equipe, regras.telasDe(quem), equipe == null ? Regras.semEquipe(quem) : null);
    }
}
