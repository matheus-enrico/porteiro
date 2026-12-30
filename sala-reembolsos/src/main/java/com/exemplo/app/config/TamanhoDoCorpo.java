package com.exemplo.app.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.web.filter.OncePerRequestFilter;

/** A central sempre diz o tamanho, e ele é pequeno. Corpo acima de 64 KB, ou sem tamanho declarado, nem é lido. */
class TamanhoDoCorpo extends OncePerRequestFilter {

    private static final int LIMITE = 64 * 1024;

    @Override
    protected void doFilterInternal(HttpServletRequest pedido, HttpServletResponse resposta, FilterChain resto) throws ServletException, IOException {
        if (pedido.getContentLengthLong() <= LIMITE && pedido.getHeader("Transfer-Encoding") == null) {
            resto.doFilter(pedido, resposta);
            return;
        }
        resposta.setStatus(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
        resposta.setContentType("application/problem+json");
        resposta.setCharacterEncoding("UTF-8");
        resposta.getWriter().write("{\"status\":413,\"title\":\"Corpo grande demais\",\"detail\":\"O limite é 64 KB.\"}");
    }
}
