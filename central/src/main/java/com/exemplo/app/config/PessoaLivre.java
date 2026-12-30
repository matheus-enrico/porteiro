package com.exemplo.app.config;

import com.exemplo.app.controller.Cracha;
import com.exemplo.app.service.AcessoService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Pessoa bloqueada para na entrada de toda rota do painel, antes de o Spring ler o que ela mandou: um 400 por dado malformado
 * não diria ao painel para encerrar a sessão.
 */
@Component
class PessoaLivre implements HandlerInterceptor, WebMvcConfigurer {

    private final AcessoService acesso;

    PessoaLivre(AcessoService acesso) {
        this.acesso = acesso;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registro) {
        registro.addInterceptor(this).addPathPatterns("/api", "/api/**");
    }

    @Override
    public boolean preHandle(HttpServletRequest pedido, HttpServletResponse resposta, Object rota) {
        // SegurancaConfig já recusou quem chega aqui sem crachá.
        acesso.exigePessoaLivre(Cracha.quem(((JwtAuthenticationToken) pedido.getUserPrincipal()).getToken()));
        return true;
    }
}
