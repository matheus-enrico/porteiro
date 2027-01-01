package com.exemplo.app.controller;

import com.exemplo.app.controller.dto.PedidoDeBloqueio;
import com.exemplo.app.model.Conflito;
import com.exemplo.app.model.EntradaInvalida;
import com.exemplo.app.model.Quem;
import com.exemplo.app.model.RegrasInvalidas;
import com.exemplo.app.model.SalaSemResposta;
import com.exemplo.app.model.SemPermissao;
import com.exemplo.app.model.TetoDoDia;
import com.exemplo.app.service.FalhaService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/** Todo erro vira uma frase simples. O detalhe fica no log. */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
class ErrosController {

    private static final Logger LOG = LoggerFactory.getLogger(ErrosController.class);
    /** Onde a rota de bloquear deixa o que leu: o corpo de um pedido só se lê uma vez. */
    static final String BLOQUEIO = "porteiro.bloqueio";

    /** O campo que diz a outro programa por que não deu. */
    static final String MOTIVO = "motivo";

    private static final Map<String, String> ACOES_DAS_REGRAS = Map.of("/api/regras/propostas", "Propor regras",
            "/api/regras/propostas/{id}/aprovar", "Aprovar regras", "/api/regras/propostas/{id}/negar", "Negar regras",
            "/api/regras/propostas/{id}/retirar", "Retirar proposta");

    private final FalhaService falhas;

    ErrosController(FalhaService falhas) {
        this.falhas = falhas;
    }

    @ExceptionHandler
    ProblemDetail entrada(EntradaInvalida e) {
        return problema(HttpStatus.BAD_REQUEST, "Dado errado", e.getMessage());
    }

    @ExceptionHandler
    ProblemDetail tipo(MethodArgumentTypeMismatchException e) {
        return problema(HttpStatus.BAD_REQUEST, "Dado errado", "o campo " + e.getName() + " não está no formato certo");
    }

    @ExceptionHandler
    ProblemDetail permissao(SemPermissao e) {
        ProblemDetail corpo = problema(HttpStatus.FORBIDDEN, "Sem permissão", e.getMessage());
        corpo.setProperty(MOTIVO, e.motivo().nome());
        return corpo;
    }

    @ExceptionHandler
    ProblemDetail teto(TetoDoDia e) {
        ProblemDetail corpo = problema(HttpStatus.TOO_MANY_REQUESTS, "Limite do dia", e.getMessage());
        corpo.setProperty(MOTIVO, "teto_do_dia");
        corpo.setProperty("volta_em", e.voltaEm());
        return corpo;
    }

    @ExceptionHandler
    ProblemDetail conflito(Conflito e) {
        return problema(HttpStatus.CONFLICT, "Não dá para fazer agora", e.getMessage(), e.detalhes());
    }

    @ExceptionHandler
    ProblemDetail regras(RegrasInvalidas e) {
        return problema(HttpStatus.UNPROCESSABLE_CONTENT, "Regras erradas", e.getMessage(), Map.of("campo", e.campo(), "problema", e.problema()));
    }

    @ExceptionHandler
    ProblemDetail naoExiste(NoResourceFoundException e) {
        return problema(HttpStatus.NOT_FOUND, "Não encontrado", "Este endereço não existe.");
    }

    @ExceptionHandler({DataAccessException.class, TransactionException.class, SalaSemResposta.class})
    ProblemDetail foraDoAr(Exception e, HttpServletRequest pedido) {
        LOG.error("O banco ou a sala falhou", e);
        if ("POST".equals(pedido.getMethod()) && pedido.getUserPrincipal() instanceof JwtAuthenticationToken cracha) {
            guarda(Cracha.quem(cracha.getToken()), pedido, e);
        }
        return problema(HttpStatus.SERVICE_UNAVAILABLE, "Sistema fora do ar", "Tente de novo daqui a pouco.");
    }

    /** As ações do painel. Aqui, e não em cada rota, porque o banco também pode falhar na porta, em PessoaLivre. As das IAs, FalhaService.vigia guarda. */
    private void guarda(Quem quem, HttpServletRequest pedido, Exception e) {
        Object id = pedido.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE) instanceof Map<?, ?> v ? v.get("id") : null;
        switch (String.valueOf(pedido.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE))) {
            case "/api/solicitacoes/{id}/aprovar" -> falhas.daSolicitacao(quem, "Aprovar", String.valueOf(id), e);
            case "/api/solicitacoes/{id}/negar" -> falhas.daSolicitacao(quem, "Negar", String.valueOf(id), e);
            case "/api/bloqueios" -> falhas.doPainel(quem, "Bloquear", alvo(pedido), e);
            case "/api/bloqueios/{id}/desbloquear" -> falhas.doPainel(quem, "Desbloquear", Map.of("bloqueio", String.valueOf(id)), e);
            default -> dasRegras(quem, pedido, id, e);
        }
    }

    /** Se não era uma ação do painel, não há o que guardar. */
    private void dasRegras(Quem quem, HttpServletRequest pedido, Object id, Exception e) {
        String acao = ACOES_DAS_REGRAS.get(String.valueOf(pedido.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE)));
        if (acao != null) {
            falhas.doPainel(quem, acao, id == null ? Map.of() : Map.of("proposta", String.valueOf(id)), e);
        }
    }

    private static Map<String, String> alvo(HttpServletRequest pedido) {
        return pedido.getAttribute(BLOQUEIO) instanceof PedidoDeBloqueio b && b.tipo() != null && b.alvo() != null
                ? Map.of("tipo", b.tipo(), "alvo", b.alvo()) : Map.of();
    }

    private static ProblemDetail problema(HttpStatus codigo, String titulo, String detalhe, Map<String, String> campos) {
        ProblemDetail corpo = problema(codigo, titulo, detalhe);
        campos.forEach(corpo::setProperty);
        return corpo;
    }

    private static ProblemDetail problema(HttpStatus codigo, String titulo, String detalhe) {
        ProblemDetail corpo = ProblemDetail.forStatusAndDetail(codigo, detalhe);
        corpo.setTitle(titulo);
        return corpo;
    }
}
