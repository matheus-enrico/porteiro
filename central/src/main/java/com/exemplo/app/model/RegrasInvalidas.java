package com.exemplo.app.model;

/** As regras não valem. Se vieram do arquivo, a central não pode iniciar; se de uma proposta, ela é recusada. A mensagem diz a linha ou o campo. */
public class RegrasInvalidas extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final String campo;
    private final String problema;

    /** {@code onde} diz de que arquivo se fala, e é vazio numa proposta. */
    public RegrasInvalidas(String onde, String campo, String problema) {
        this(onde, campo, problema, null);
    }

    public RegrasInvalidas(String onde, String campo, String problema, Throwable causa) {
        super(onde + (campo.isEmpty() ? "" : "campo " + campo + ": ") + problema, causa);
        this.campo = campo;
        this.problema = problema;
    }

    public String campo() {
        return campo;
    }

    public String problema() {
        return problema;
    }
}
