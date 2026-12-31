package com.exemplo.app.controller;

import com.exemplo.app.controller.dto.Negacao;
import com.exemplo.app.controller.dto.PaginaDeSolicitacoes;
import com.exemplo.app.controller.dto.Resolvida;
import com.exemplo.app.controller.dto.SolicitacaoDaTela;
import com.exemplo.app.model.MotivoDaRecusa;
import com.exemplo.app.model.Quem;
import com.exemplo.app.model.Resolucao;
import com.exemplo.app.model.SemPermissao;
import com.exemplo.app.service.AcessoService;
import com.exemplo.app.service.AprovacaoService;
import com.exemplo.app.service.RegrasService;
import com.exemplo.app.service.SolicitacaoService;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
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

/** Só com o crachá do painel: o da IA, mesmo o de quem aprova, para em SegurancaConfig. */
@RestController
@RequestMapping("/api/solicitacoes")
class SolicitacaoController {

    private final SolicitacaoService solicitacoes;
    private final AprovacaoService aprovacoes;
    private final AcessoService acesso;
    private final RegrasService regras;

    SolicitacaoController(SolicitacaoService solicitacoes, AprovacaoService aprovacoes, AcessoService acesso, RegrasService regras) {
        this.solicitacoes = solicitacoes;
        this.aprovacoes = aprovacoes;
        this.acesso = acesso;
        this.regras = regras;
    }

    @GetMapping
    PaginaDeSolicitacoes pagina(@AuthenticationPrincipal Jwt cracha, @RequestParam(defaultValue = "1") int pagina) {
        Quem quem = Cracha.quem(cracha);
        acesso.exigeTela(quem, "aprovacoes");
        SolicitacaoService.Pagina lida = solicitacoes.pagina(quem, pagina);
        return new PaginaDeSolicitacoes(lida.solicitacoes().stream().map(SolicitacaoDaTela::de).toList(), lida.mais(), lida.aguardando(),
                lida.total().toPlainString(), lida.agora(), regras.agora().fuso().getId());
    }

    @PostMapping("/{id}/aprovar")
    ResponseEntity<?> aprova(@AuthenticationPrincipal Jwt cracha, @PathVariable UUID id) {
        return resposta(aprovacoes.aprova(Cracha.quem(cracha), id));
    }

    @PostMapping("/{id}/negar")
    ResponseEntity<?> nega(@AuthenticationPrincipal Jwt cracha, @PathVariable UUID id, @RequestBody(required = false) Negacao negacao) {
        return resposta(aprovacoes.nega(Cracha.quem(cracha), id, negacao == null ? null : negacao.motivo()));
    }

    /** Aqui a transação já acabou: a recusa que o serviço gravou no histórico não se perde com a exceção. */
    private static ResponseEntity<?> resposta(Resolucao r) {
        return switch (r.tipo()) {
            case FEITA -> ResponseEntity.ok(new Resolvida(r.situacao(), r.mensagem()));
            case RECUSADA -> {
                ProblemDetail corpo = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, r.mensagem());
                corpo.setTitle("Já não dá para resolver");
                corpo.setProperty("situacao", r.situacao());
                yield ResponseEntity.status(HttpStatus.CONFLICT).body(corpo);
            }
            case SEM_PERMISSAO -> throw new SemPermissao(r.mensagem(), MotivoDaRecusa.SEM_PERMISSAO);
            case NAO_ENCONTRADA -> throw new ResponseStatusException(HttpStatus.NOT_FOUND, r.mensagem());
        };
    }
}
