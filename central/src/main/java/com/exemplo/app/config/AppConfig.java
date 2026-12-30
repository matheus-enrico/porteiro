package com.exemplo.app.config;

import com.exemplo.app.model.Regras;
import java.nio.file.Path;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
class AppConfig {

    @Bean
    Regras regras(@Value("${porteiro.politicas}") Path arquivo) {
        return LeitorDeRegras.le(arquivo);
    }

    @Bean
    Clock relogio() {
        return Clock.systemUTC();
    }
}
