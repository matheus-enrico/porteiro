package com.exemplo.app.config;

import com.exemplo.app.model.Regras;
import com.exemplo.app.model.RegrasInvalidas;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.core.TokenStreamLocation;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.exc.UnrecognizedPropertyException;
import tools.jackson.dataformat.yaml.YAMLMapper;

/** Lê politicas.yaml e recusa o arquivo inteiro se um campo estiver errado: regra pela metade seria pior do que não iniciar. */
final class LeitorDeRegras {

    private static final YAMLMapper YAML = YAMLMapper.builder()
            .propertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            // Sem isto, 60.9 chamadas viravam 60 sem aviso.
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .build();

    private final String arquivo;

    private LeitorDeRegras(String arquivo) {
        this.arquivo = arquivo;
    }

    record Arquivo(String fuso, Integer prazoDaSolicitacaoMinutos, Integer chamadasPorMinuto, BigDecimal reembolsoDiretoPorDia,
            Gastos gastos, Telas telas, Map<String, Regras.Equipe> equipes) {
    }

    record Telas(List<String> aprovacoes, List<String> historico, List<String> bloqueios, List<String> assistente, List<String> gastos) {
    }

    record Gastos(Integer tokensPorPessoaPorDia) {
    }

    static Regras le(Path caminho) {
        byte[] conteudo;
        try {
            conteudo = Files.readAllBytes(caminho);
        } catch (IOException e) {
            throw new RegrasInvalidas("não consegui ler " + caminho.toAbsolutePath(), e);
        }
        return new LeitorDeRegras(caminho.getFileName().toString()).confere(conteudo);
    }

    private Regras confere(byte[] conteudo) {
        Arquivo lido;
        try {
            lido = YAML.readValue(new String(conteudo, StandardCharsets.UTF_8), Arquivo.class);
        } catch (JacksonException e) {
            throw new RegrasInvalidas(explica(e), e);
        }
        if (lido == null) {
            throw erro("equipes", "o arquivo está vazio");
        }
        Map<String, Regras.Equipe> equipes = presente("equipes", lido.equipes());
        equipes.forEach((nome, equipe) -> confereEquipe("equipes." + nome, equipe, equipes));
        return new Regras(versao(conteudo), fuso(lido.fuso()),
                positivo("prazo_da_solicitacao_minutos", lido.prazoDaSolicitacaoMinutos()),
                positivo("chamadas_por_minuto", lido.chamadasPorMinuto()),
                dinheiro("reembolso_direto_por_dia", lido.reembolsoDiretoPorDia()),
                teto("gastos.tokens_por_pessoa_por_dia", presente("gastos", lido.gastos()).tokensPorPessoaPorDia()),
                telas(presente("telas", lido.telas()), equipes), Map.copyOf(equipes));
    }

    private void confereEquipe(String campo, Regras.Equipe equipe, Map<String, Regras.Equipe> equipes) {
        if (equipe == null) {
            throw erro(campo, "está vazio. Equipe sem ação se escreve com {}");
        }
        if (equipe.consultarPedido() != null) {
            nomes(campo + ".consultar_pedido.ias", equipe.consultarPedido().ias());
        }
        if (equipe.reembolsarPedido() != null) {
            confereReembolso(campo + ".reembolsar_pedido.", equipe.reembolsarPedido(), equipes);
        }
        if (equipe.verSolicitacao() != null) {
            nomes(campo + ".ver_solicitacao.ias", equipe.verSolicitacao().ias());
        }
    }

    private void confereReembolso(String onde, Regras.Reembolso reembolso, Map<String, Regras.Equipe> equipes) {
        nomes(onde + "ias", reembolso.ias());
        BigDecimal direto = dinheiro(onde + "valor_direto", reembolso.valorDireto());
        if (direto.compareTo(dinheiro(onde + "valor_com_aprovacao", reembolso.valorComAprovacao())) > 0) {
            throw erro(onde + "valor_direto", "é maior que valor_com_aprovacao");
        }
        existe(onde + "aprovadores", presente(onde + "aprovadores", reembolso.aprovadores()), equipes);
    }

    private Map<String, List<String>> telas(Telas telas, Map<String, Regras.Equipe> equipes) {
        Map<String, List<String>> todas = new TreeMap<>();
        todas.put("aprovacoes", presente("telas.aprovacoes", telas.aprovacoes()));
        todas.put("historico", presente("telas.historico", telas.historico()));
        todas.put("bloqueios", presente("telas.bloqueios", telas.bloqueios()));
        todas.put("assistente", presente("telas.assistente", telas.assistente()));
        todas.put("gastos", presente("telas.gastos", telas.gastos()));
        todas.forEach((tela, quais) -> quais.forEach(equipe -> existe("telas." + tela, equipe, equipes)));
        return todas;
    }

    private void nomes(String campo, List<String> nomes) {
        if (presente(campo, nomes).isEmpty() || nomes.stream().anyMatch(n -> n == null || n.isBlank())) {
            throw erro(campo, "precisa de pelo menos um nome, e nenhum em branco");
        }
    }

    private void existe(String campo, String equipe, Map<String, Regras.Equipe> equipes) {
        if (equipe == null || !equipes.containsKey(equipe)) {
            throw erro(campo, "a equipe " + equipe + " não existe em equipes");
        }
    }

    private ZoneId fuso(String fuso) {
        try {
            return ZoneId.of(presente("fuso", fuso));
        } catch (DateTimeException e) {
            throw new RegrasInvalidas(erro("fuso", "não conheço " + fuso + ". Um exemplo é Europe/Lisbon").getMessage(), e);
        }
    }

    private int positivo(String campo, Integer valor) {
        if (presente(campo, valor) <= 0) {
            throw erro(campo, "precisa ser maior que zero");
        }
        return valor;
    }

    /** Zero vale: ninguém usa o modelo. */
    private int teto(String campo, Integer valor) {
        if (presente(campo, valor) < 0) {
            throw erro(campo, "não pode ser negativo");
        }
        return valor;
    }

    private BigDecimal dinheiro(String campo, BigDecimal valor) {
        if (presente(campo, valor).signum() < 0) {
            throw erro(campo, "não pode ser negativo");
        }
        if (valor.stripTrailingZeros().scale() > 2) {
            throw erro(campo, "tem mais de duas casas decimais");
        }
        return valor;
    }

    private <T> T presente(String campo, T valor) {
        if (valor == null) {
            throw erro(campo, "falta este campo");
        }
        return valor;
    }

    private RegrasInvalidas erro(String campo, String problema) {
        return new RegrasInvalidas(arquivo + ", campo " + campo + ": " + problema);
    }

    private String explica(JacksonException e) {
        TokenStreamLocation lugar = e.getLocation();
        boolean desconhecido = e instanceof UnrecognizedPropertyException;
        // O campo desconhecido só é notado no fim do bloco: a linha seria a errada, e o nome já basta.
        String onde = arquivo + (desconhecido || lugar == null || lugar.getLineNr() < 1 ? "" : ", linha " + lugar.getLineNr());
        if (e instanceof DatabindException d && !d.getPath().isEmpty()) {
            onde += ", campo " + d.getPath().stream().map(JacksonException.Reference::getPropertyName)
                    .map(n -> n == null ? "[item]" : n).collect(Collectors.joining("."));
        }
        return onde + ": " + (desconhecido ? "campo desconhecido" : "valor ou formato errado");
    }

    /** O começo do resumo do arquivo: qualquer mudança nele vira outra versão, sem ninguém ter de lembrar de numerar. */
    private static String versao(byte[] conteudo) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(conteudo)).substring(0, 12);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
