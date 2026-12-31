package com.exemplo.app.controller;

import com.exemplo.app.controller.dto.EnvioDeRecusas;
import com.exemplo.app.controller.dto.Limites;
import com.exemplo.app.model.Regras;
import com.exemplo.app.service.ProvaService;
import com.exemplo.app.service.RecusaService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** O que os outros programas pedem à central. Menos as chaves, tudo exige a prova da entrada, conferida em SoDaEntrada. */
@RestController
@RequestMapping("/interno")
class InternoController {

    private final ProvaService provas;
    private final Regras regras;
    private final RecusaService recusas;

    InternoController(ProvaService provas, Regras regras, RecusaService recusas) {
        this.provas = provas;
        this.regras = regras;
        this.recusas = recusas;
    }

    /** Com estas chaves as salas conferem que a ordem veio da central. São públicas: com elas só se confere, não se assina. */
    @GetMapping(path = "/chaves", produces = MediaType.APPLICATION_JSON_VALUE)
    String chaves() {
        return provas.chavesPublicas();
    }

    @GetMapping("/regras")
    Limites regras() {
        return new Limites(regras.chamadasPorMinuto());
    }

    @PostMapping("/recusas")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void recusas(@RequestBody EnvioDeRecusas envio) {
        recusas.recebe(envio.id(), envio.confere());
    }
}
