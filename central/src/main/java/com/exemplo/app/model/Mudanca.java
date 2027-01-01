package com.exemplo.app.model;

/** Um campo das regras que muda. {@code campo} usa os nomes do arquivo; {@code de} nulo é o que entra, e {@code para} nulo, o que sai. */
public record Mudanca(String campo, String de, String para, String sentido) {

    public static final String LIBERA = "libera mais";
    public static final String RESTRINGE = "restringe";
    public static final String MUDA = "muda";
}
