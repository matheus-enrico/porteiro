package com.exemplo.app.service;

import com.exemplo.app.model.Regras;
import com.exemplo.app.model.RegrasInvalidas;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.core.TokenStreamLocation;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.cfg.MapperBuilder;
import tools.jackson.databind.exc.UnrecognizedPropertyException;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * Lê as regras, de politicas.yaml ou de uma proposta, com as mesmas exigências, e recusa tudo se um campo estiver errado: regra pela
 * metade seria pior do que não iniciar.
 */
final class LeitorDeRegras {

    private static final ObjectMapper YAML = exigente(YAMLMapper.builder());
    private static final ObjectMapper JSON = exigente(JsonMapper.builder());

    private LeitorDeRegras() {
    }

    record Escritas(String fuso, Integer prazoDaSolicitacaoMinutos, Integer chamadasPorMinuto, BigDecimal reembolsoDiretoPorDia,
            Gastos gastos, Telas telas, List<String> aprovadoresDasRegras, Map<String, Regras.Equipe> equipes) {
    }

    record Telas(List<String> aprovacoes, List<String> historico, List<String> bloqueios, List<String> assistente, List<String> gastos,
            List<String> regras) {
    }

    record Gastos(Integer tokensPorPessoaPorDia) {
    }

    private static <M extends ObjectMapper, B extends MapperBuilder<M, B>> M exigente(B construtor) {
        return construtor.propertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE)
                .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                // Sem isto, 60.9 chamadas viravam 60 sem aviso.
                .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
                .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                .build();
    }

    static Regras le(Path caminho) {
        String conteudo;
        try {
            conteudo = Files.readString(caminho);
        } catch (IOException e) {
            throw new RegrasInvalidas("", "", "não consegui ler " + caminho.toAbsolutePath(), e);
        }
        return le(YAML, conteudo, caminho.getFileName() + ", ");
    }

    /** O que veio numa proposta ou está guardado no banco. */
    static Regras le(String json) {
        return le(JSON, json, "");
    }

    private static Regras le(ObjectMapper formato, String conteudo, String onde) {
        Escritas lidas;
        try {
            lidas = formato.readValue(conteudo, Escritas.class);
        } catch (JacksonException e) {
            throw explica(e, onde);
        }
        return new ConferenciaDasRegras(onde).confere(lidas);
    }

    private static RegrasInvalidas explica(JacksonException e, String onde) {
        TokenStreamLocation lugar = e.getLocation();
        boolean desconhecido = e instanceof UnrecognizedPropertyException;
        // O campo desconhecido só é notado no fim do bloco: a linha seria a errada, e o nome já basta. Numa proposta, linha não diz nada.
        String linha = desconhecido || onde.isEmpty() || lugar == null || lugar.getLineNr() < 1 ? "" : "linha " + lugar.getLineNr() + ", ";
        String campo = e instanceof DatabindException d ? d.getPath().stream().map(JacksonException.Reference::getPropertyName)
                .map(n -> n == null ? "[item]" : n).collect(Collectors.joining(".")) : "";
        return new RegrasInvalidas(onde + linha, campo, desconhecido ? "campo desconhecido" : "valor ou formato errado", e);
    }
}
