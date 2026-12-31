package com.exemplo.app.config;

import com.exemplo.app.controller.RecusaDeCracha;
import com.exemplo.app.service.ProvaDaEntradaService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.AndRequestMatcher;
import org.springframework.security.web.util.matcher.NegatedRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

/** /mcp e /interno só atendem a entrada. Vem antes do crachá: sem a prova, nem ele é lido. */
class SoDaEntrada extends OncePerRequestFilter {

    private static final RequestMatcher FECHADAS = new AndRequestMatcher(
            new OrRequestMatcher(rota("/mcp/**"), rota("/interno/**")),
            // As chaves públicas são o que as salas usam para conferir a central. Elas não têm prova.
            new NegatedRequestMatcher(PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.GET, "/interno/chaves")));

    private final ProvaDaEntradaService provas;
    private final RecusaDeCracha recusa;

    SoDaEntrada(ProvaDaEntradaService provas, RecusaDeCracha recusa) {
        this.provas = provas;
        this.recusa = recusa;
    }

    private static RequestMatcher rota(String caminho) {
        return PathPatternRequestMatcher.withDefaults().matcher(caminho);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest pedido) {
        return !FECHADAS.matches(pedido);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest pedido, HttpServletResponse resposta, FilterChain resto) throws ServletException, IOException {
        if (provas.serve(pedido.getHeader(RecusaDeCracha.PROVA))) {
            resto.doFilter(pedido, resposta);
        } else {
            recusa.semProva(pedido, resposta);
        }
    }
}
