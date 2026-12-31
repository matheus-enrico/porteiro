package com.exemplo.app.service;

import com.exemplo.app.model.RegrasInvalidas;
import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.regex.Pattern;

/** Confere um valor das regras de cada vez: nome, número, dinheiro e fuso. */
final class ConferenciaDeValores {

    static final int LETRAS_MAXIMAS = 50;
    private static final BigDecimal DINHEIRO_MAXIMO = new BigDecimal("1000000.00");
    // Controle, letra invisível e separador de linha, que quebram o banco ou enganam quem aprova, e espaço nas pontas.
    private static final Pattern ENGANA = Pattern.compile("[\\p{Cc}\\p{Cf}\\p{Cs}\\p{Zl}\\p{Zp}]|^\\s|\\s$");

    private final String onde;

    ConferenciaDeValores(String onde) {
        this.onde = onde;
    }

    void nome(String campo, String nome) {
        if (nome == null || nome.isBlank()) {
            throw erro(campo, "um nome está em branco");
        }
        if (nome.codePointCount(0, nome.length()) > LETRAS_MAXIMAS) {
            throw erro(campo, "um nome passa de " + LETRAS_MAXIMAS + " letras");
        }
        if (ENGANA.matcher(nome).find()) {
            throw erro(campo, "um nome tem quebra de linha, letra invisível ou espaço na ponta");
        }
    }

    ZoneId fuso(String fuso) {
        try {
            return ZoneId.of(presente("fuso", fuso));
        } catch (DateTimeException e) {
            throw new RegrasInvalidas(onde, "fuso", "não conheço " + Texto.curto(fuso, LETRAS_MAXIMAS) + ". Um exemplo é Europe/Lisbon", e);
        }
    }

    int positivo(String campo, Integer valor, int maximo) {
        if (presente(campo, valor) == 0) {
            throw erro(campo, "precisa ser maior que zero");
        }
        return ate(campo, valor, maximo);
    }

    /** Zero vale: um teto de zero tokens quer dizer que ninguém usa o modelo. */
    int ate(String campo, Integer valor, int maximo) {
        if (presente(campo, valor) < 0) {
            throw erro(campo, "não pode ser negativo");
        }
        if (valor > maximo) {
            throw erro(campo, "passa de " + Texto.inteiro(maximo));
        }
        return valor;
    }

    /** O tamanho vem antes das casas: 1e999999999 cabe em 11 letras, e escrito por extenso ocuparia a memória. */
    BigDecimal dinheiro(String campo, BigDecimal valor) {
        if (presente(campo, valor).signum() < 0) {
            throw erro(campo, "não pode ser negativo");
        }
        if (valor.compareTo(DINHEIRO_MAXIMO) > 0) {
            throw erro(campo, "passa de " + Texto.euros(DINHEIRO_MAXIMO));
        }
        BigDecimal curto = valor.stripTrailingZeros();
        if (curto.scale() > 2) {
            throw erro(campo, "tem mais de duas casas decimais");
        }
        return curto.setScale(2);
    }

    <T> T presente(String campo, T valor) {
        if (valor == null) {
            throw erro(campo, "falta este campo");
        }
        return valor;
    }

    RegrasInvalidas erro(String campo, String problema) {
        return new RegrasInvalidas(onde, campo, problema);
    }
}
