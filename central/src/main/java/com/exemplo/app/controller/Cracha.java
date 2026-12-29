package com.exemplo.app.controller;

import com.exemplo.app.model.Quem;
import java.util.List;
import org.springframework.security.oauth2.jwt.Jwt;

/** Tira do crachá quem é a pessoa e qual é a IA. É o único lugar de onde isso sai. */
public final class Cracha {

    private Cracha() {
    }

    public static boolean completo(Jwt cracha) {
        return temTexto(cracha.getClaimAsString("preferred_username")) && temTexto(cracha.getClaimAsString("azp"));
    }

    public static Quem quem(Jwt cracha) {
        String pessoa = cracha.getClaimAsString("preferred_username");
        String nome = cracha.getClaimAsString("name");
        List<String> equipes = cracha.getClaimAsStringList("equipes");
        return new Quem(pessoa, temTexto(nome) ? nome : pessoa, equipes == null ? List.of() : equipes, cracha.getClaimAsString("azp"));
    }

    private static boolean temTexto(String texto) {
        return texto != null && !texto.isBlank();
    }
}
