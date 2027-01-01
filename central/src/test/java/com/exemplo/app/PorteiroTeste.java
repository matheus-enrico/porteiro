package com.exemplo.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.math.BigDecimal;
import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.convert.converter.Converter;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Usa a central pela rota, como uma IA e como o painel. Cada teste inventa a sua pessoa e o seu pedido: nenhum depende do outro. */
@SpringBootTest
@AutoConfigureMockMvc
public abstract class PorteiroTeste {

    protected static final SalasDeMentira SALAS = new SalasDeMentira();
    protected static final EntradaDeMentira ENTRADA = new EntradaDeMentira();
    private static final AtomicLong PROXIMO_PEDIDO = new AtomicLong(1_000_000);

    @Autowired
    protected MockMvc mvc;
    @Autowired
    protected JsonMapper json;
    @Autowired
    private Converter<Jwt, AbstractAuthenticationToken> papeis;
    @Value("${teste.banco:${SPRING_DATASOURCE_URL}}")
    private String endereco;
    @Value("${spring.datasource.username}")
    private String dono;

    @DynamicPropertySource
    static void osOutros(DynamicPropertyRegistry propriedades) {
        propriedades.add("porteiro.entrada", ENTRADA::endereco);
        propriedades.add("porteiro.sala-pedidos", SALAS::endereco);
        propriedades.add("porteiro.sala-reembolsos", SALAS::endereco);
    }

    /** Um banco vazio, só para quem muda as regras: elas valem para a central inteira, e os outros testes usam as da loja. */
    protected static String bancoNovo(String nome) {
        String comum = System.getenv("SPRING_DATASOURCE_URL");
        String banco = comum.substring(comum.lastIndexOf('/') + 1) + "_" + nome;
        JdbcClient dono = JdbcClient.create(new DriverManagerDataSource(comum, System.getenv("SPRING_DATASOURCE_USERNAME"), ""));
        dono.sql("drop database if exists " + banco + " with (force)").update();
        dono.sql("create database " + banco).update();
        return comum.substring(0, comum.lastIndexOf('/') + 1) + banco;
    }

    protected static void usaBancoNovo(DynamicPropertyRegistry propriedades, String nome) {
        String endereco = bancoNovo(nome);
        propriedades.add("spring.datasource.url", () -> endereco);
        propriedades.add("teste.banco", () -> endereco);
    }

    @AfterEach
    void salasVoltam() {
        SALAS.tudoNormal();
    }

    /** O dono das tabelas, para preparar e conferir. A central usa outro papel, com menos poder. */
    protected JdbcClient banco() {
        return JdbcClient.create(donoDasTabelas());
    }

    protected DriverManagerDataSource donoDasTabelas() {
        return new DriverManagerDataSource(endereco, dono, "");
    }

    protected static String pessoaNova(String nome) {
        return nome + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    protected long pedidoNovo(String valor) {
        long numero = PROXIMO_PEDIDO.incrementAndGet();
        SALAS.pedido(numero, valor);
        return numero;
    }

    /** Um crachá já conferido. A conferência de verdade está em CrachaTests. */
    protected RequestPostProcessor cracha(String pessoa, String ia, String... equipes) {
        Jwt cracha = Jwt.withTokenValue("teste").header("alg", "none").claim("preferred_username", pessoa).claim("name", pessoa + " Teste")
                .claim("azp", ia).claim("aud", List.of("painel".equals(ia) ? "central-painel" : "central-mcp"))
                .claim("equipes", List.of(equipes)).build();
        return jwt().jwt(cracha).authorities(papeis.convert(cracha).getAuthorities());
    }

    protected RequestPostProcessor gerente(String pessoa) {
        return cracha(pessoa, "claude-code", "gerencia");
    }

    /** Um pedido a /mcp como a entrada manda, com a prova dela. */
    protected static MockHttpServletRequestBuilder porMcp() {
        return post("/mcp").header("X-Prova", ENTRADA.prova());
    }

    protected MockHttpServletResponse mcp(RequestPostProcessor cracha, String corpo) throws Exception {
        MockHttpServletResponse resposta = mvc.perform(porMcp().with(cracha).contentType("application/json").content(corpo)).andReturn().getResponse();
        resposta.setCharacterEncoding("UTF-8");
        return resposta;
    }

    /** Usa a ferramenta e devolve o que a IA leria. */
    protected JsonNode chama(RequestPostProcessor cracha, String ferramenta, Map<String, ?> campos) throws Exception {
        String corpo = json.writeValueAsString(Map.of("jsonrpc", "2.0", "id", 1, "method", "tools/call",
                "params", Map.of("name", ferramenta, "arguments", campos)));
        MockHttpServletResponse resposta = mcp(cracha, corpo);
        assertThat(resposta.getStatus()).as(resposta.getContentAsString()).isEqualTo(200);
        return json.readTree(json.readTree(resposta.getContentAsString()).at("/result/content/0/text").asString());
    }

    protected static Map<String, Object> reembolso(long pedido, Object valor, String id) {
        Map<String, Object> campos = new LinkedHashMap<>();
        campos.put("pedido", pedido);
        campos.put("valor", valor);
        campos.put("motivo", "Produto veio quebrado");
        campos.put("id", id);
        return campos;
    }

    protected JsonNode reembolsa(RequestPostProcessor cracha, long pedido, String valor) throws Exception {
        return chama(cracha, "reembolsar_pedido", reembolso(pedido, new BigDecimal(valor), UUID.randomUUID().toString()));
    }

    /** Na primeira chamada de alguém, gravar o nome já faz as outras esperarem. Quem prova travas precisa de alguém que já apareceu. */
    protected String gerenteConhecido() throws Exception {
        String pessoa = pessoaNova("bruno");
        chama(gerente(pessoa), "consultar_pedido", Map.of("pedido", 120));
        return pessoa;
    }

    protected static String resultado(JsonNode resposta) {
        return resposta.path("resultado").asString();
    }

    protected static String mensagem(JsonNode resposta) {
        return resposta.path("mensagem").asString();
    }

    protected MockHttpServletResponse painel(String caminho, String pessoa, String... equipes) throws Exception {
        MockHttpServletResponse resposta = mvc.perform(get(URI.create(caminho)).with(cracha(pessoa, "painel", equipes))).andReturn().getResponse();
        resposta.setCharacterEncoding("UTF-8");
        return resposta;
    }

    /** Uma ação do painel. {@code corpo} pode ser nulo. */
    protected MockHttpServletResponse envia(String caminho, String corpo, String pessoa, String... equipes) throws Exception {
        var pedido = post(URI.create(caminho)).with(cracha(pessoa, "painel", equipes));
        MockHttpServletResponse resposta = mvc.perform(corpo == null ? pedido : pedido.contentType("application/json").content(corpo)).andReturn().getResponse();
        resposta.setCharacterEncoding("UTF-8");
        return resposta;
    }

    protected MockHttpServletResponse aprova(String solicitacao) throws Exception {
        return envia("/api/solicitacoes/" + solicitacao + "/aprovar", null, "elisa", "direcao");
    }

    protected MockHttpServletResponse nega(String solicitacao, String corpo) throws Exception {
        return envia("/api/solicitacoes/" + solicitacao + "/negar", corpo, "elisa", "direcao");
    }

    /** O id de uma solicitação nova, que espera aprovação. */
    protected String solicitacaoNova(String pessoa, long pedido, String valor) throws Exception {
        JsonNode resposta = reembolsa(gerente(pessoa), pedido, valor);
        assertThat(resultado(resposta)).isEqualTo("aguardando");
        return resposta.path("solicitacao").asString();
    }

    protected String situacaoVistaPor(RequestPostProcessor cracha, String solicitacao) throws Exception {
        JsonNode resposta = chama(cracha, "ver_solicitacao", Map.of("solicitacao", solicitacao));
        return "negado".equals(resultado(resposta)) ? mensagem(resposta) : resultado(resposta);
    }

    protected void vence(String solicitacao) {
        banco().sql("update solicitacoes set criada_em = now() - interval '30 minutes', vence_em = now() where id = :id")
                .param("id", UUID.fromString(solicitacao)).update();
    }

    /** O histórico de uma pessoa, da linha mais nova para a mais antiga, visto pela auditoria. */
    protected JsonNode historicoDe(String pessoa) throws Exception {
        MockHttpServletResponse resposta = painel("/api/historico?pessoa=" + pessoa, "carla", "auditoria");
        assertThat(resposta.getStatus()).isEqualTo(200);
        return json.readTree(resposta.getContentAsString()).path("linhas");
    }

    protected List<String> eventosDe(String pessoa) throws Exception {
        List<String> eventos = new ArrayList<>();
        historicoDe(pessoa).forEach(l -> eventos.add(l.path("evento").asString()));
        return eventos;
    }

    protected int reembolsosPagos(String pessoa) {
        return pagosDe(pessoa).size();
    }

    protected BigDecimal totalPago(String pessoa) {
        return pagosDe(pessoa).stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** Conta pela sala, e não pelo que a central acha: é lá que o dinheiro sai. Aceita {@code %} no fim. */
    protected List<BigDecimal> pagosDe(String pessoa) {
        return banco().sql("select id, valor from pagamentos where pessoa like :p").param("p", pessoa)
                .query((r, n) -> SALAS.pagou(r.getObject("id", UUID.class)) ? r.getBigDecimal("valor") : null).list().stream().filter(Objects::nonNull).toList();
    }

    protected List<UUID> pagamentosDe(String pessoa) {
        return banco().sql("select id from pagamentos where pessoa = :p order by criado_em").param("p", pessoa).query(UUID.class).list();
    }

    protected List<String> situacoesDosPagamentos(String pessoa) {
        return banco().sql("select situacao from pagamentos where pessoa = :p order by criado_em").param("p", pessoa).query(String.class).list();
    }

    /** Um pagamento de antes. {@code solicitacao} pode ser nula, e {@code quando} é uma expressão do banco. */
    protected void pagoAntes(String pessoa, long pedido, String valor, String solicitacao, String quando) {
        UUID id = UUID.randomUUID();
        banco().sql("insert into pagamentos (id, pedido, valor, valor_do_pedido, pessoa, equipe, ia, motivo, id_chamada, solicitacao_id, situacao, criado_em, resolvido_em) "
                + "values (:id, :pedido, :valor, :doPedido, :pessoa, 'gerencia', 'claude-code', 'x', :id::text, :solicitacao::uuid, 'pago', " + quando + ", now())")
                .param("id", id).param("pedido", pedido).param("valor", new BigDecimal(valor)).param("doPedido", SALAS.valorDoPedido(pedido))
                .param("pessoa", pessoa).param("solicitacao", solicitacao, java.sql.Types.VARCHAR).update();
        SALAS.jaPagou(id, pedido, new BigDecimal(valor));
    }

    /** Como se os 5 segundos em que não se mexe num pagamento já tivessem passado. */
    protected void passamCincoSegundos(String pessoa) {
        banco().sql("update pagamentos set criado_em = criado_em - interval '6 seconds' where pessoa = :p").param("p", pessoa).update();
    }

    protected void bloqueia(String tipo, String alvo) {
        banco().sql("insert into bloqueios (id, tipo, alvo, motivo, bloqueado_por, bloqueado_em) values (gen_random_uuid(), :t, :a, 'teste', 'diego', now())")
                .param("t", tipo).param("a", alvo).update();
    }

    protected void desbloqueia(String alvo) {
        banco().sql("update bloqueios set desbloqueado_em = now(), desbloqueado_por = 'diego', motivo_do_desbloqueio = 'teste' where alvo = :a")
                .param("a", alvo).update();
    }

    /** Solta todas de uma vez, e devolve o que cada uma recebeu. */
    protected static <T> List<T> juntas(List<Callable<T>> tarefas) throws Exception {
        CyclicBarrier largada = new CyclicBarrier(tarefas.size());
        try (ExecutorService grupo = Executors.newFixedThreadPool(tarefas.size())) {
            List<Future<T>> futuras = tarefas.stream().map(t -> grupo.submit(() -> {
                largada.await();
                return t.call();
            })).toList();
            List<T> respostas = new ArrayList<>();
            for (Future<T> futura : futuras) {
                respostas.add(futura.get());
            }
            return respostas;
        }
    }
}
