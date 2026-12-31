package com.exemplo.app.config;

import com.exemplo.app.controller.SoDaCentral;
import java.time.Clock;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
class AppConfig {

    @Bean
    Clock relogio() {
        return Clock.systemUTC();
    }

    @Bean
    WebMvcConfigurer porta(SoDaCentral soDaCentral) {
        return new WebMvcConfigurer() {
            @Override
            public void addInterceptors(InterceptorRegistry registro) {
                registro.addInterceptor(soDaCentral);
            }
        };
    }

    @Bean
    FilterRegistrationBean<TamanhoDoCorpo> tamanhoDoCorpo() {
        FilterRegistrationBean<TamanhoDoCorpo> filtro = new FilterRegistrationBean<>(new TamanhoDoCorpo());
        filtro.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return filtro;
    }
}
