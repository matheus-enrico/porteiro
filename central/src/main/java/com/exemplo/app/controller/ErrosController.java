package com.exemplo.app.controller;

import com.exemplo.app.model.Conflito;
import com.exemplo.app.model.EntradaInvalida;
import com.exemplo.app.model.SemPermissao;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/** Todo erro vira uma frase simples. O detalhe fica no log. */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
class ErrosController {

    private static final Logger LOG = LoggerFactory.getLogger(ErrosController.class);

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
        corpo.setProperty("bloqueada", e.bloqueada());
        return corpo;
    }

    @ExceptionHandler
    ProblemDetail conflito(Conflito e) {
        return problema(HttpStatus.CONFLICT, "Não dá para fazer agora", e.getMessage());
    }

    @ExceptionHandler
    ProblemDetail naoExiste(NoResourceFoundException e) {
        return problema(HttpStatus.NOT_FOUND, "Não encontrado", "Este endereço não existe.");
    }

    @ExceptionHandler({DataAccessException.class, TransactionException.class})
    ProblemDetail banco(Exception e) {
        LOG.error("O banco falhou", e);
        return problema(HttpStatus.SERVICE_UNAVAILABLE, "Sistema fora do ar", "Nada foi feito. Tente de novo.");
    }

    private static ProblemDetail problema(HttpStatus codigo, String titulo, String detalhe) {
        ProblemDetail corpo = ProblemDetail.forStatusAndDetail(codigo, detalhe);
        corpo.setTitle(titulo);
        return corpo;
    }
}
