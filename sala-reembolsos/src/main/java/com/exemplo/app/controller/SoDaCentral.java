package com.exemplo.app.controller;

import com.exemplo.app.service.ProvaService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Sem a prova da central, a rota nem começa: o corpo não chega a ser lido. Vale para toda rota, menos as abertas aqui: uma nova
 * nasce fechada, e o endereço escrito de outro jeito cai na mesma conferência.
 */
@Component
public class SoDaCentral implements HandlerInterceptor {

    private static final Logger LOG = LoggerFactory.getLogger(SoDaCentral.class);

    private final ProvaService provas;

    SoDaCentral(ProvaService provas) {
        this.provas = provas;
    }

    @Override
    public boolean preHandle(HttpServletRequest pedido, HttpServletResponse resposta, Object rota) throws IOException {
        if (aberta(rota) || provas.serve(pedido.getHeader("X-Prova"))) {
            return true;
        }
        LOG.warn("Chamada recusada: não trouxe a prova da central");
        resposta.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        resposta.setContentType("application/problem+json");
        resposta.setCharacterEncoding("UTF-8");
        resposta.getWriter().write("{\"status\":401,\"title\":\"Sem prova\",\"detail\":\"Esta sala só atende a central.\"}");
        return false;
    }

    /** O que não é método de rota é endereço que não existe, e responde 404. */
    private static boolean aberta(Object rota) {
        return !(rota instanceof HandlerMethod metodo) || SaudeController.class.equals(metodo.getBeanType())
                || ErrorController.class.isAssignableFrom(metodo.getBeanType());
    }
}
