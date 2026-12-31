package com.exemplo.app.controller;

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

/** O detalhe fica no log. Para a central, 503 não diz se pagou: ela manda encerrar para saber. */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
class ErrosController {

    private static final Logger LOG = LoggerFactory.getLogger(ErrosController.class);

    @ExceptionHandler({DataAccessException.class, TransactionException.class})
    ProblemDetail banco(Exception e) {
        LOG.error("O banco falhou", e);
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, "Tente de novo daqui a pouco.");
    }
}
