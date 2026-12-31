package com.exemplo.app.controller;

import com.exemplo.app.controller.dto.GastoDeHoje;
import com.exemplo.app.controller.dto.PaginaDeGastos;
import com.exemplo.app.controller.dto.PessoaSugerida;
import com.exemplo.app.model.EntradaInvalida;
import com.exemplo.app.model.Quem;
import com.exemplo.app.model.Regras;
import com.exemplo.app.service.AcessoService;
import com.exemplo.app.service.GastoService;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Só leitura. Quem reserva e acerta é a entrada, em InternoController. */
@RestController
@RequestMapping("/api/gastos")
class GastoController {

    private static final int TEXTO_MAXIMO = 100;

    private final GastoService gastos;
    private final AcessoService acesso;
    private final Regras regras;

    GastoController(GastoService gastos, AcessoService acesso, Regras regras) {
        this.gastos = gastos;
        this.acesso = acesso;
        this.regras = regras;
    }

    @GetMapping
    PaginaDeGastos pagina(@AuthenticationPrincipal Jwt cracha, @RequestParam(defaultValue = "7") int dias,
            @RequestParam(defaultValue = "") String pessoa, @RequestParam(defaultValue = "1") int pagina) {
        acesso.exigeTela(Cracha.quem(cracha), "gastos");
        confere("pessoa", pessoa);
        GastoService.Pagina lida = gastos.pagina(dias, pessoa.isBlank() ? null : pessoa, pagina);
        return new PaginaDeGastos(lida.linhas().stream().map(PaginaDeGastos.Linha::de).toList(), lida.mais(), regras.tokensPorPessoaPorDia(),
                new PaginaDeGastos.Hoje(lida.hoje().tokens(), lida.hoje().pessoas()), regras.fuso().getId());
    }

    @GetMapping("/pessoas")
    List<PessoaSugerida> pessoas(@AuthenticationPrincipal Jwt cracha, @RequestParam(defaultValue = "") String comeca) {
        acesso.exigeTela(Cracha.quem(cracha), "gastos");
        confere("comeca", comeca);
        return gastos.sugestoes(comeca).stream().map(p -> new PessoaSugerida(p.pessoa(), p.nome(), p.equipe())).toList();
    }

    /** O PostgreSQL não aceita o caractere zero em texto: sem isto, ele viraria erro do servidor. */
    private static void confere(String campo, String valor) {
        if (valor.length() > TEXTO_MAXIMO || valor.indexOf('\0') >= 0) {
            throw new EntradaInvalida("o campo " + campo + " não está no formato certo");
        }
    }

    /** É por aqui que a central recusa a tela do assistente a quem não a tem. */
    @GetMapping("/hoje")
    GastoDeHoje hoje(@AuthenticationPrincipal Jwt cracha) {
        Quem quem = Cracha.quem(cracha);
        acesso.exigeTela(quem, "assistente");
        GastoService.Hoje hoje = gastos.hoje(quem);
        return new GastoDeHoje(hoje.tokens(), regras.tokensPorPessoaPorDia(), hoje.estimado(), hoje.voltaEm());
    }
}
