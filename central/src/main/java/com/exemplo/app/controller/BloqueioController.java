package com.exemplo.app.controller;

import com.exemplo.app.controller.dto.AlvoSugerido;
import com.exemplo.app.controller.dto.Bloqueada;
import com.exemplo.app.controller.dto.BloqueioDaTela;
import com.exemplo.app.controller.dto.Desbloqueio;
import com.exemplo.app.controller.dto.PaginaDeBloqueios;
import com.exemplo.app.controller.dto.PedidoDeBloqueio;
import com.exemplo.app.service.AcessoService;
import com.exemplo.app.service.AlvoService;
import com.exemplo.app.service.BloqueioService;
import com.exemplo.app.service.RegrasService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Só para a equipe que abre a tela de bloqueios. */
@RestController
@RequestMapping("/api/bloqueios")
class BloqueioController {

    private static final String TELA = "bloqueios";

    private final BloqueioService bloqueios;
    private final AlvoService alvos;
    private final AcessoService acesso;
    private final RegrasService regras;

    BloqueioController(BloqueioService bloqueios, AlvoService alvos, AcessoService acesso, RegrasService regras) {
        this.bloqueios = bloqueios;
        this.alvos = alvos;
        this.acesso = acesso;
        this.regras = regras;
    }

    @GetMapping
    PaginaDeBloqueios pagina(@AuthenticationPrincipal Jwt cracha, @RequestParam(defaultValue = "1") int pagina) {
        acesso.exigeTela(Cracha.quem(cracha), TELA);
        BloqueioService.Pagina lida = bloqueios.pagina(pagina);
        return new PaginaDeBloqueios(lida.bloqueios().stream().map(BloqueioDaTela::de).toList(), lida.mais(), lida.quantos(), lida.agora(),
                regras.agora().fuso().getId());
    }

    @GetMapping("/alvos")
    List<AlvoSugerido> alvos(@AuthenticationPrincipal Jwt cracha, @RequestParam(defaultValue = "") String tipo,
            @RequestParam(defaultValue = "") String comeca) {
        acesso.exigeTela(Cracha.quem(cracha), TELA);
        return alvos.sugestoes(tipo, comeca).stream().map(a -> new AlvoSugerido(a.pessoa(), a.nome(), a.equipe())).toList();
    }

    @PostMapping
    Bloqueada bloqueia(@AuthenticationPrincipal Jwt cracha, @RequestBody PedidoDeBloqueio pedido, HttpServletRequest http) {
        http.setAttribute(ErrosController.BLOQUEIO, pedido);
        return resposta(bloqueios.bloqueia(Cracha.quem(cracha), pedido.tipo(), pedido.alvo(), pedido.motivo()));
    }

    @PostMapping("/{id}/desbloquear")
    Bloqueada desbloqueia(@AuthenticationPrincipal Jwt cracha, @PathVariable UUID id, @RequestBody Desbloqueio pedido) {
        return resposta(bloqueios.desbloqueia(Cracha.quem(cracha), id, pedido.motivo())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Bloqueio não encontrado.")));
    }

    private static Bloqueada resposta(BloqueioService.Feito feito) {
        return new Bloqueada(feito.id(), feito.mensagem());
    }
}
