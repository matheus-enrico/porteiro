package com.exemplo.app.controller;

import com.exemplo.app.controller.dto.Negacao;
import com.exemplo.app.controller.dto.PaginaDeVersoes;
import com.exemplo.app.controller.dto.PedidoDeProposta;
import com.exemplo.app.controller.dto.PropostaFeita;
import com.exemplo.app.controller.dto.RegrasDaTela;
import com.exemplo.app.controller.dto.VersaoDaTela;
import com.exemplo.app.service.PropostaService;
import com.exemplo.app.service.TelaDeRegrasService;
import java.util.Optional;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Ver e mudar as regras. Só com o crachá do painel: o de uma IA, mesmo o de quem aprova, para em SegurancaConfig. */
@RestController
@RequestMapping("/api/regras")
class RegrasController {

    private final TelaDeRegrasService tela;
    private final PropostaService propostas;

    RegrasController(TelaDeRegrasService tela, PropostaService propostas) {
        this.tela = tela;
        this.propostas = propostas;
    }

    @GetMapping
    RegrasDaTela regras(@AuthenticationPrincipal Jwt cracha) {
        TelaDeRegrasService.Agora agora = tela.agora(Cracha.quem(cracha));
        TelaDeRegrasService.Pode pode = agora.pode();
        return new RegrasDaTela(VersaoDaTela.de(agora.versao()), agora.versao().conteudo(), PropostaService.SO_PELO_ARQUIVO,
                agora.aberta().map(RegrasDaTela.Aberta::de).orElse(null),
                new RegrasDaTela.Pode(pode.propor(), pode.resolver(), pode.resolver(), pode.retirar()), agora.fuso().getId());
    }

    @GetMapping("/versoes")
    PaginaDeVersoes versoes(@AuthenticationPrincipal Jwt cracha, @RequestParam(defaultValue = "1") int pagina) {
        TelaDeRegrasService.Pagina lida = tela.pagina(Cracha.quem(cracha), pagina);
        return new PaginaDeVersoes(lida.versoes().stream().map(VersaoDaTela::de).toList(), lida.mais(), lida.fuso().getId());
    }

    @PostMapping("/propostas")
    @ResponseStatus(HttpStatus.CREATED)
    PropostaFeita propoe(@AuthenticationPrincipal Jwt cracha, @RequestBody PedidoDeProposta pedido) {
        return PropostaFeita.de(propostas.propoe(Cracha.quem(cracha), pedido.partida(), String.valueOf(pedido.regras()), pedido.motivo()));
    }

    @PostMapping("/propostas/{id}/aprovar")
    PropostaFeita aprova(@AuthenticationPrincipal Jwt cracha, @PathVariable UUID id) {
        return achada(propostas.aprova(Cracha.quem(cracha), id));
    }

    @PostMapping("/propostas/{id}/negar")
    PropostaFeita nega(@AuthenticationPrincipal Jwt cracha, @PathVariable UUID id, @RequestBody(required = false) Negacao negacao) {
        return achada(propostas.nega(Cracha.quem(cracha), id, negacao == null ? null : negacao.motivo()));
    }

    @PostMapping("/propostas/{id}/retirar")
    PropostaFeita retira(@AuthenticationPrincipal Jwt cracha, @PathVariable UUID id) {
        return achada(propostas.retira(Cracha.quem(cracha), id));
    }

    private static PropostaFeita achada(Optional<PropostaService.Feita> feita) {
        return feita.map(PropostaFeita::de).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Proposta não encontrada."));
    }
}
