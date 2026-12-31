package com.exemplo.app.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.regex.Pattern;

/** Limpa o que vem de fora e escreve dinheiro como na tela. */
final class Texto {

    // Um crachá é três pedaços em base64 separados por ponto, e o começo é sempre este.
    private static final Pattern CRACHA = Pattern.compile("eyJ[\\w-]{5,}(\\.[\\w-]*){0,2}|(?i:bearer)\\s+\\S+");
    // Controle e formatação invisível: quebram o banco (o zero) ou enganam quem lê (o que inverte a ordem das letras).
    private static final Pattern INVISIVEL = Pattern.compile("[\\p{Cc}\\p{Cf}\\p{Cs}\\s]+");

    private Texto() {
    }

    /** Sem crachá e sem caractere invisível: é o que pode ser guardado. */
    static String limpo(String texto) {
        return CRACHA.matcher(INVISIVEL.matcher(texto).replaceAll(" ")).replaceAll("[crachá apagado]").strip();
    }

    static String curto(String texto, int limite) {
        String limpo = limpo(texto);
        return limpo.codePointCount(0, limpo.length()) <= limite ? limpo : limpo.substring(0, limpo.offsetByCodePoints(0, limite - 1)) + "…";
    }

    static String euros(BigDecimal valor) {
        return formato("#,##0.00").format(valor.setScale(2, RoundingMode.HALF_UP)) + " €";
    }

    static String inteiro(long valor) {
        return formato("#,##0").format(valor);
    }

    private static DecimalFormat formato(String qual) {
        DecimalFormatSymbols simbolos = new DecimalFormatSymbols();
        simbolos.setGroupingSeparator('.');
        simbolos.setDecimalSeparator(',');
        return new DecimalFormat(qual, simbolos);
    }
}
