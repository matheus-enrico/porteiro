package com.exemplo.app.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.exemplo.app.BancoNoMeio;
import com.exemplo.app.KeycloakDeMentira;
import com.exemplo.app.PorteiroTeste;
import com.nimbusds.jose.jwk.RSAKey;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** A seção 5 do SPEC: o que acontece quando o banco ou o Keycloak para. O teste confere pelo banco de verdade, por fora do defeito. */
class FalhasTests extends PorteiroTeste {

    private static final String DE_VERDADE = System.getenv("SPRING_DATASOURCE_URL");
    private static final BancoNoMeio BANCO = new BancoNoMeio(DE_VERDADE);
    private static final KeycloakDeMentira KEYCLOAK = new KeycloakDeMentira();
    private static final String CONSULTA = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":\"consultar_pedido\",\"arguments\":{\"pedido\":120}}}";
    private static final String LISTA = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/list\"}";
    private static final long CINCO_SEGUNDOS = 5000;

    @DynamicPropertySource
    static void noMeio(DynamicPropertyRegistry propriedades) {
        propriedades.add("spring.datasource.url", () -> BANCO.endereco(DE_VERDADE));
        propriedades.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", KEYCLOAK::emissor);
        propriedades.add("porteiro.chaves-guardadas", () -> "1s");
    }

    @AfterEach
    void volta() throws InterruptedException {
        bancoVolta();
        KEYCLOAK.sai(false);
    }

    @AfterAll
    static void para() {
        KEYCLOAK.para();
    }

    /** Uma conexão usada há menos de meio segundo não é conferida antes de servir: a primeira chamada ainda receberia "tente de novo". */
    private static void bancoVolta() throws InterruptedException {
        BANCO.volta();
        Thread.sleep(600);
    }

    private record Medida(String oque, String resposta, long ms) {
    }

    private static Callable<Medida> mede(String oque, Callable<String> acao) {
        return () -> {
            long inicio = System.nanoTime();
            String resposta = acao.call();
            return new Medida(oque, resposta, (System.nanoTime() - inicio) / 1_000_000);
        };
    }

    private static String codigo(MockHttpServletResponse resposta) throws Exception {
        assertThat(resposta.getContentAsString()).doesNotContain("Exception", "SQL", "postgres", "hikari", "Hikari", "JDBC");
        return String.valueOf(resposta.getStatus());
    }

    /** Tudo o que a central faz, ao mesmo tempo, com mais gente do que conexões. */
    private void semBancoNadaAconteceEmAte5Segundos() throws Exception {
        String bruno = gerenteConhecido();
        long pedido = pedidoNovo("480.00");
        String aberta = solicitacaoNova(bruno, pedidoNovo("480.00"), "300.00");
        String id = UUID.randomUUID().toString();
        Map<String, Object> reembolso = reembolso(pedido, new BigDecimal("50.00"), id);

        List<Callable<Medida>> tarefas = new ArrayList<>();
        for (int i = 0; i < 15; i++) {
            tarefas.add(mede("reembolsar", () -> resultado(chama(gerente(bruno), "reembolsar_pedido", reembolso))));
        }
        tarefas.add(mede("consultar", () -> resultado(chama(gerente(bruno), "consultar_pedido", Map.of("pedido", 120)))));
        tarefas.add(mede("aprovar", () -> codigo(aprova(aberta))));
        tarefas.add(mede("bloquear", () -> codigo(envia("/api/bloqueios", "{\"tipo\":\"pessoa\",\"alvo\":\"" + bruno + "\",\"motivo\":\"x\"}", "diego", "seguranca"))));
        tarefas.add(mede("histórico", () -> codigo(painel("/api/historico", "carla", "auditoria"))));
        tarefas.add(mede("quem sou", () -> codigo(painel("/api/eu", "carla", "auditoria"))));
        tarefas.add(mede("sem crachá", () -> codigo(mvc.perform(post("/mcp").content(CONSULTA)).andReturn().getResponse())));
        tarefas.add(mede("listar ferramentas", () -> codigo(mcp(gerente(bruno), LISTA))));
        falha.run();
        List<Medida> medidas = juntas(tarefas);

        Map<String, String> esperado = Map.of("reembolsar", "falhou", "consultar", "falhou", "aprovar", "503", "bloquear", "503", "histórico", "503",
                "quem sou", "503", "sem crachá", "401", "listar ferramentas", "503");
        assertThat(medidas).allSatisfy(m -> {
            assertThat(m.resposta()).as(m.toString()).isEqualTo(esperado.get(m.oque()));
            assertThat(m.ms()).as(m.toString()).isLessThan(CINCO_SEGUNDOS);
        });
        assertThat(reembolsosPagos(bruno)).isZero();

        bancoVolta();
        // A IA repete com o mesmo id, como a resposta mandou.
        assertThat(resultado(chama(gerente(bruno), "reembolsar_pedido", reembolso))).isEqualTo("concluído");
        assertThat(aprova(aberta).getStatus()).isEqualTo(200);
        assertThat(reembolsosPagos(bruno)).isEqualTo(2);
    }

    private Runnable falha;

    @Test
    void bancoTravadoNaoPagaNadaERespondeEmAte5Segundos() throws Exception {
        falha = BANCO::trava;
        semBancoNadaAconteceEmAte5Segundos();
    }

    @Test
    void bancoParadoNaoPagaNadaERespondeEmAte5Segundos() throws Exception {
        falha = BANCO::para;
        semBancoNadaAconteceEmAte5Segundos();
    }

    /** Alguém segura a linha do pedido e não solta: o banco está bom, mas a chamada não pode esperar para sempre. */
    @Test
    void pedidoPresoPorOutroNaoPrendeAChamada() throws Exception {
        String bruno = gerenteConhecido();
        long pedido = pedidoNovo("480.00");
        try (var outro = java.sql.DriverManager.getConnection(DE_VERDADE, System.getenv("SPRING_DATASOURCE_USERNAME"), "")) {
            outro.setAutoCommit(false);
            outro.createStatement().execute("select 1 from pedidos where numero = " + pedido + " for update");
            Medida medida = mede("reembolsar", () -> resultado(reembolsa(gerente(bruno), pedido, "10.00"))).call();

            assertThat(medida.resposta()).isEqualTo("falhou");
            assertThat(medida.ms()).isLessThan(CINCO_SEGUNDOS);
        }
        assertThat(resultado(reembolsa(gerente(bruno), pedido, "10.00"))).isEqualTo("concluído");
    }

    @Test
    void semConseguirLerOsBloqueiosAChamadaENegada() throws Exception {
        String bruno = gerenteConhecido();
        String aberta = solicitacaoNova(bruno, pedidoNovo("480.00"), "300.00");
        banco().sql("alter table bloqueios rename to bloqueios_escondida").update();
        try {
            assertThat(resultado(reembolsa(gerente(bruno), pedidoNovo("480.00"), "10.00"))).isEqualTo("falhou");
            assertThat(resultado(chama(gerente(bruno), "consultar_pedido", Map.of("pedido", 120)))).isEqualTo("falhou");
            assertThat(codigo(aprova(aberta))).isEqualTo("503");
            assertThat(codigo(painel("/api/eu", bruno, "gerencia"))).isEqualTo("503");
        } finally {
            banco().sql("alter table bloqueios_escondida rename to bloqueios").update();
        }
        assertThat(reembolsosPagos(bruno)).isZero();
    }

    private int entra(String cracha) throws Exception {
        return mvc.perform(post("/mcp").header("Authorization", "Bearer " + cracha).content(CONSULTA)).andReturn().getResponse().getStatus();
    }

    /** As chaves guardadas (aqui, por 1 segundo) vencem com o Keycloak parado, e o crachá que ainda vale continua entrando. */
    @Test
    void keycloakParadoNaoTiraQuemJaEntrou() throws Exception {
        String cracha = KEYCLOAK.assinado(d -> { });
        assertThat(entra(cracha)).isEqualTo(200);
        KEYCLOAK.sai(true);
        Thread.sleep(1500);

        assertThat(entra(cracha)).isEqualTo(200);
        assertThat(entra(KEYCLOAK.assinado(KeycloakDeMentira.novaChave(), d -> { }))).isEqualTo(401);
        assertThat(entra(KEYCLOAK.assinado(d -> d.expirationTime(new java.util.Date(System.currentTimeMillis() - 1000))))).isEqualTo(401);
    }

    /** O Keycloak troca de chave: quem chega com a nova entra na primeira chamada, sem esperar as guardadas vencerem. */
    @Test
    void chaveTrocadaNoKeycloakValeNaPrimeiraChamada() throws Exception {
        assertThat(entra(KEYCLOAK.assinado(d -> { }))).isEqualTo(200);
        RSAKey antiga = KEYCLOAK.troca(KeycloakDeMentira.novaChave("chave-nova"));
        try {
            assertThat(entra(KEYCLOAK.assinado(d -> { }))).isEqualTo(200);
        } finally {
            KEYCLOAK.troca(antiga);
        }
    }
}
