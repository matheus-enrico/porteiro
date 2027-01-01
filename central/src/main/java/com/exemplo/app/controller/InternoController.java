package com.exemplo.app.controller;

import com.exemplo.app.controller.dto.Acerto;
import com.exemplo.app.controller.dto.EnvioDeRecusas;
import com.exemplo.app.controller.dto.Limites;
import com.exemplo.app.controller.dto.PedidoDeReserva;
import com.exemplo.app.service.GastoService;
import com.exemplo.app.service.ProvaService;
import com.exemplo.app.service.RecusaService;
import com.exemplo.app.service.RegrasService;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** O que os outros programas pedem à central. Menos as chaves, tudo exige a prova da entrada, conferida em SoDaEntrada. */
@RestController
@RequestMapping("/interno")
class InternoController {

    private final ProvaService provas;
    private final RegrasService regras;
    private final RecusaService recusas;
    private final GastoService gastos;

    InternoController(ProvaService provas, RegrasService regras, RecusaService recusas, GastoService gastos) {
        this.provas = provas;
        this.regras = regras;
        this.recusas = recusas;
        this.gastos = gastos;
    }

    /** Com estas chaves as salas conferem que a ordem veio da central. São públicas: com elas só se confere, não se assina. */
    @GetMapping(path = "/chaves", produces = MediaType.APPLICATION_JSON_VALUE)
    String chaves() {
        return provas.chavesPublicas();
    }

    @GetMapping("/regras")
    Limites regras() {
        return new Limites(regras.agora().chamadasPorMinuto());
    }

    @PostMapping("/recusas")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void recusas(@RequestBody EnvioDeRecusas envio) {
        recusas.recebe(envio.id(), envio.confere());
    }

    /** Antes de cada pergunta ao modelo. O gasto é da pessoa do crachá, que vem junto com a prova. */
    @PostMapping("/gastos")
    @ResponseStatus(HttpStatus.OK)
    void reserva(@AuthenticationPrincipal Jwt cracha, @RequestBody PedidoDeReserva pedido) {
        PedidoDeReserva certo = pedido.confere();
        gastos.reserva(Cracha.quem(cracha), certo.id(), certo.modelo(), certo.tokens());
    }

    /** Sem o crachá: o acerto pode chegar muito depois, quando ele já venceu. */
    @PostMapping("/gastos/{id}/acertar")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void acerta(@PathVariable UUID id, @RequestBody Acerto acerto) {
        if (!gastos.acerta(id, acerto.confere())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Esta reserva não existe.");
        }
    }
}
