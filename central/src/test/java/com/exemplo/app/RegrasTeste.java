package com.exemplo.app;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/** Para os testes que mudam as regras: um banco só deles, com as da loja de volta depois de cada um. */
public abstract class RegrasTeste extends PorteiroTeste {

    protected String bruno;

    @DynamicPropertySource
    static void bancoSoDasRegras(DynamicPropertyRegistry propriedades) {
        usaBancoNovo(propriedades, "regras");
    }

    @BeforeEach
    void gerenteNovo() {
        bruno = pessoaNova("bruno");
    }

    @AfterEach
    void regrasDaLoja() {
        JdbcClient banco = banco();
        banco.sql("update propostas_de_regras set situacao = 'cancelada', resolvida_em = now() where situacao = 'aguardando'").update();
        banco.sql("insert into versoes_das_regras (resumo, conteudo, origem, motivo, mudancas, desde) "
                + "select resumo, conteudo, 'arquivo', 'fim do teste', '[]', now() from versoes_das_regras order by numero limit 1").update();
    }

    protected JsonNode le(MockHttpServletResponse resposta) throws Exception {
        return json.readTree(resposta.getContentAsString());
    }

    protected JsonNode regras() throws Exception {
        MockHttpServletResponse resposta = painel("/api/regras", "elisa", "direcao");
        assertThat(resposta.getStatus()).as(resposta.getContentAsString()).isEqualTo(200);
        return le(resposta);
    }

    protected static ObjectNode reembolso(ObjectNode regras) {
        return (ObjectNode) regras.at("/equipes/gerencia/reembolsar_pedido");
    }

    /** O corpo de uma proposta: as regras de agora com uma mudança. */
    protected String proposta(Consumer<ObjectNode> muda) throws Exception {
        JsonNode agora = regras();
        ObjectNode novas = (ObjectNode) agora.path("regras").deepCopy();
        muda.accept(novas);
        ObjectNode corpo = json.createObjectNode().put("partida", agora.at("/versao/numero").asLong()).put("motivo", "Natal chegou");
        corpo.set("regras", novas);
        return corpo.toString();
    }

    protected MockHttpServletResponse propoe(String corpo, String pessoa, String equipe) throws Exception {
        return envia("/api/regras/propostas", corpo, pessoa, equipe);
    }

    /** O id de uma proposta nova do Bruno. */
    protected String proposto(Consumer<ObjectNode> muda) throws Exception {
        MockHttpServletResponse resposta = propoe(proposta(muda), bruno, "gerencia");
        assertThat(resposta.getStatus()).as(resposta.getContentAsString()).isEqualTo(201);
        return le(resposta).path("id").asString();
    }

    protected MockHttpServletResponse resolve(String id, String como, String pessoa, String equipe) throws Exception {
        return envia("/api/regras/propostas/" + id + "/" + como, null, pessoa, equipe);
    }

    /** Bruno propõe, Elisa aprova. */
    protected String muda(Consumer<ObjectNode> muda) throws Exception {
        String id = proposto(muda);
        MockHttpServletResponse resposta = resolve(id, "aprovar", "elisa", "direcao");
        assertThat(resposta.getStatus()).as(resposta.getContentAsString()).isEqualTo(200);
        return id;
    }

    protected String limiteDireto() throws Exception {
        return regras().at("/regras/equipes/gerencia/reembolsar_pedido/valor_direto").asString();
    }

    protected String situacaoDa(String proposta) {
        return banco().sql("select situacao from propostas_de_regras where id = :id").param("id", UUID.fromString(proposta)).query(String.class).single();
    }

    /** As linhas do histórico de uma proposta, na ordem em que aconteceram. */
    protected JsonNode caminhoDa(String proposta) throws Exception {
        long linha = banco().sql("select min(id) from historico where chamada_id = :id").param("id", UUID.fromString(proposta)).query(Long.class).single();
        return le(painel("/api/historico/" + linha, "carla", "auditoria"));
    }
}
