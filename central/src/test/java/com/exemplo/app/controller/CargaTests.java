package com.exemplo.app.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.exemplo.app.KeycloakDeMentira;
import com.exemplo.app.PorteiroTeste;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * 100 pessoas ao mesmo tempo, cada uma com o seu crachá assinado, pela rede. desempenho.json não serve aqui: ele repete um pedido
 * com um crachá só, e a 61ª chamada do minuto seria recusada. O resultado fica em target/carga.txt.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "spring.datasource.hikari.maximum-pool-size=50")
@DirtiesContext
class CargaTests extends PorteiroTeste {

    private static final int PESSOAS = 100;
    /** Cada pessoa pode 60 por minuto. */
    private static final int CHAMADAS = 50;
    private static final KeycloakDeMentira KEYCLOAK = new KeycloakDeMentira();

    @LocalServerPort
    private int porta;

    @DynamicPropertySource
    static void emissor(DynamicPropertyRegistry propriedades) {
        propriedades.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", KEYCLOAK::emissor);
    }

    @AfterAll
    static void para() {
        KEYCLOAK.para();
    }

    @Test
    void cemPessoasAoMesmoTempoRecebemEmAte300Milissegundos() throws Exception {
        // O computador do GitHub é mais lento e varia: a esteira dá a mesma folga às medidas de desempenho.json.
        double limite = 300 * Double.parseDouble(System.getenv().getOrDefault("DESEMPENHO_FOLGA", "1"));
        // Outra turma aquece antes: a meta é da central em uso, não do primeiro minuto depois de ligar.
        juntas(turma("aquece"));
        List<Callable<List<Long>>> pessoas = turma("gente");
        long inicio = System.nanoTime();
        List<Long> tempos = juntas(pessoas).stream().flatMap(List::stream).sorted().toList();
        double segundos = (System.nanoTime() - inicio) / 1e9;

        long p95 = tempos.get((int) (tempos.size() * 0.95));
        String linha = "%d pessoas ao mesmo tempo, %d chamadas em %.1f s: metade em até %d ms, 95%% em até %d ms, a pior em %d ms, sem erro".formatted(
                PESSOAS, tempos.size(), segundos, tempos.get(tempos.size() / 2), p95, tempos.getLast());
        Files.writeString(Path.of("target", "carga.txt"), linha + "\n");
        assertThat(p95).as(linha).isLessThanOrEqualTo((long) limite);
        // 25 reembolsos de 5 € cada uma, e nenhum a mais.
        assertThat(totalPago("gente-%")).isEqualByComparingTo("12500.00");
    }

    private List<Callable<List<Long>>> turma(String quem) throws Exception {
        List<Callable<List<Long>>> pessoas = new ArrayList<>();
        for (int i = 0; i < PESSOAS; i++) {
            String nome = pessoaNova(quem);
            String cracha = KEYCLOAK.assinado(d -> d.claim("preferred_username", nome).claim("name", nome).claim("equipes", List.of("gerencia")));
            long pedido = pedidoNovo("480.00");
            pessoas.add(() -> usa(cracha, pedido));
        }
        return pessoas;
    }

    /** Metade consulta, metade reembolsa. */
    private List<Long> usa(String cracha, long pedido) throws Exception {
        List<Long> tempos = new ArrayList<>();
        try (HttpClient rede = HttpClient.newHttpClient()) {
            for (int i = 0; i < CHAMADAS; i++) {
                Map<String, ?> campos = i % 2 == 0 ? Map.of("pedido", pedido) : reembolso(pedido, new BigDecimal("5.00"), UUID.randomUUID().toString());
                String corpo = json.writeValueAsString(Map.of("jsonrpc", "2.0", "id", i, "method", "tools/call",
                        "params", Map.of("name", i % 2 == 0 ? "consultar_pedido" : "reembolsar_pedido", "arguments", campos)));
                HttpRequest chamada = HttpRequest.newBuilder(URI.create("http://localhost:" + porta + "/mcp")).header("Authorization", "Bearer " + cracha)
                        .header("X-Prova", ENTRADA.prova()).header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(corpo)).build();
                long inicio = System.nanoTime();
                HttpResponse<String> resposta = rede.send(chamada, HttpResponse.BodyHandlers.ofString());
                tempos.add((System.nanoTime() - inicio) / 1_000_000);
                assertThat(resposta.statusCode()).as(resposta.body()).isEqualTo(200);
                assertThat(resposta.body()).contains("concluído");
            }
        }
        return tempos;
    }
}
