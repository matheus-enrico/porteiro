package com.exemplo.app.controller;

import com.exemplo.app.service.ProvaService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Com estas chaves as salas conferem que a ordem veio da central. São públicas: com elas só se confere, não se assina. */
@RestController
class ChavesController {

    private final ProvaService provas;

    ChavesController(ProvaService provas) {
        this.provas = provas;
    }

    @GetMapping(path = "/interno/chaves", produces = MediaType.APPLICATION_JSON_VALUE)
    String chaves() {
        return provas.chavesPublicas();
    }
}
