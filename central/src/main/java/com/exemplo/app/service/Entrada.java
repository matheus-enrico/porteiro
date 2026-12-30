package com.exemplo.app.service;

import com.exemplo.app.model.EntradaInvalida;
import com.exemplo.app.model.PedidoDeReembolso;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/** Confere os campos que a IA enviou. Nada aqui é confiável: tipo, tamanho e formato são vistos um a um. */
final class Entrada {

    private static final int MOTIVO_MAXIMO = 300;
    private static final List<String> CAMPOS = List.of("pedido", "valor", "motivo", "id", "solicitacao");
    private static final Pattern NUMERO = Pattern.compile("[1-9]\\d{0,9}");
    private static final Pattern VALOR = Pattern.compile("-?\\d{1,12}(\\.\\d{1,10})?");
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9._:-]{1,100}");

    private static final Pattern SOLICITACAO = Pattern.compile("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}");

    private Entrada() {
    }

    /** O que vai para o histórico: só os campos conhecidos, curtos e limpos. */
    static Map<String, String> paraHistorico(Map<String, Object> campos) {
        Map<String, String> guardados = new LinkedHashMap<>();
        for (String campo : CAMPOS) {
            Object valor = campos.get(campo);
            if (valor != null) {
                guardados.put(campo, Texto.curto(simples(valor), MOTIVO_MAXIMO));
            }
        }
        return guardados;
    }

    static long pedido(Map<String, Object> campos) {
        String numero = simples(campos.get("pedido"));
        if (!NUMERO.matcher(numero).matches()) {
            throw new EntradaInvalida("o número do pedido só tem algarismos, como 120");
        }
        return Long.parseLong(numero);
    }

    static PedidoDeReembolso reembolso(Map<String, Object> campos) {
        return new PedidoDeReembolso(pedido(campos), valor(campos), motivo(campos), idChamada(campos));
    }

    static boolean ehSolicitacao(String id) {
        return SOLICITACAO.matcher(id).matches();
    }

    static UUID solicitacao(Map<String, Object> campos) {
        if (campos.get("solicitacao") instanceof String id && ehSolicitacao(id)) {
            return UUID.fromString(id);
        }
        throw new EntradaInvalida("o número da solicitação é o que veio na resposta do reembolso, como 0b0e7a52-1c5d-4c3e-9a55-6a1f0c8b7d21");
    }

    /** O motivo de quem nega é opcional. Nulo quando não veio nada que se leia. */
    static String motivoDeQuemNega(String motivo) {
        if (motivo == null || Texto.limpo(motivo).isEmpty()) {
            return null;
        }
        return motivoCurto(motivo);
    }

    /** O motivo de quem bloqueia ou desbloqueia. */
    static String motivoObrigatorio(String motivo) {
        if (motivo == null || Texto.limpo(motivo).isEmpty()) {
            throw new EntradaInvalida("escreva o motivo");
        }
        return motivoCurto(motivo);
    }

    /** O id único, se for válido. */
    static String idChamada(Map<String, Object> campos) {
        if (campos.get("id") instanceof String id && ID.matcher(id).matches()) {
            return id;
        }
        throw new EntradaInvalida("o id precisa ser um texto de 1 a 100 letras sem acento, algarismos, ponto, dois-pontos, hífen ou sublinhado");
    }

    private static BigDecimal valor(Map<String, Object> campos) {
        String texto = simples(campos.get("valor"));
        if (!VALOR.matcher(texto).matches()) {
            throw new EntradaInvalida("o valor é um número em euros, com ponto e até duas casas decimais, como 50.00");
        }
        BigDecimal valor = new BigDecimal(texto).stripTrailingZeros();
        if (valor.signum() <= 0) {
            throw new EntradaInvalida("o valor precisa ser maior que zero");
        }
        if (valor.scale() > 2) {
            throw new EntradaInvalida("o valor tem mais de duas casas decimais");
        }
        return valor.setScale(2);
    }

    private static String motivo(Map<String, Object> campos) {
        if (!(campos.get("motivo") instanceof String motivo) || Texto.limpo(motivo).isEmpty()) {
            throw new EntradaInvalida("escreva o motivo do reembolso");
        }
        return motivoCurto(motivo);
    }

    private static String motivoCurto(String motivo) {
        if (motivo.codePointCount(0, motivo.length()) > MOTIVO_MAXIMO) {
            throw new EntradaInvalida("o motivo passa de " + MOTIVO_MAXIMO + " letras");
        }
        return Texto.limpo(motivo);
    }

    /** Número e texto viram texto. Lista e objeto não são valor de campo nenhum: viram vazio, que nenhum formato aceita. */
    private static String simples(Object valor) {
        return switch (valor) {
            case String s -> s;
            // 1e400000 cabe em 8 letras, e escrito por extenso ocuparia a memória. A conta é em long: com 1e2147483647, em int, ela dá a volta.
            case BigDecimal d -> Math.abs((long) d.precision() - d.scale()) > 20 || d.scale() > 20 ? "" : d.toPlainString();
            case Integer _, Long _ -> valor.toString();
            case BigInteger b -> b.bitLength() > 100 ? "" : b.toString();
            case Double d -> simples(BigDecimal.valueOf(d));
            case null, default -> "";
        };
    }
}
