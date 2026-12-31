package com.exemplo.app.service;

import com.exemplo.app.model.Regras;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import tools.jackson.databind.json.JsonMapper;

/** Escreve as regras sempre do mesmo jeito, com os nomes do arquivo: conteúdo igual dá texto e resumo iguais, venha de onde vier. */
final class ConteudoDasRegras {

    private static final JsonMapper JSON = JsonMapper.shared();
    private static final int LETRAS_DO_RESUMO = 12;

    private ConteudoDasRegras() {
    }

    static String escreve(Regras r) {
        Map<String, Object> equipes = new TreeMap<>();
        r.equipes().forEach((nome, equipe) -> equipes.put(nome, equipe(equipe)));
        return JSON.writeValueAsString(new TreeMap<>(Map.of("fuso", r.fuso().getId(), "prazo_da_solicitacao_minutos", r.prazoDaSolicitacaoMinutos(),
                "chamadas_por_minuto", r.chamadasPorMinuto(), "reembolso_direto_por_dia", r.reembolsoDiretoPorDia().toPlainString(),
                "gastos", Map.of("tokens_por_pessoa_por_dia", r.tokensPorPessoaPorDia()), "telas", new TreeMap<>(r.telas()),
                "aprovadores_das_regras", r.aprovadoresDasRegras(), "equipes", equipes)));
    }

    private static Map<String, Object> equipe(Regras.Equipe equipe) {
        Map<String, Object> acoes = new TreeMap<>();
        if (equipe.consultarPedido() != null) {
            acoes.put("consultar_pedido", ias(equipe.consultarPedido().ias()));
        }
        if (equipe.verSolicitacao() != null) {
            acoes.put("ver_solicitacao", ias(equipe.verSolicitacao().ias()));
        }
        Regras.Reembolso reembolso = equipe.reembolsarPedido();
        if (reembolso != null) {
            acoes.put("reembolsar_pedido", new TreeMap<>(Map.of("ias", reembolso.ias(), "valor_direto", reembolso.valorDireto().toPlainString(),
                    "valor_com_aprovacao", reembolso.valorComAprovacao().toPlainString(), "aprovadores", reembolso.aprovadores())));
        }
        return acoes;
    }

    private static Map<String, Object> ias(List<String> ias) {
        return Map.of("ias", ias);
    }

    static String resumo(Regras regras) {
        try {
            byte[] resumo = MessageDigest.getInstance("SHA-256").digest(escreve(regras).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(resumo).substring(0, LETRAS_DO_RESUMO);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
