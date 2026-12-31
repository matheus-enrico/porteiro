package com.exemplo.app.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.exemplo.app.PorteiroTeste;
import com.exemplo.app.SalasDeMentira.Modo;
import com.exemplo.app.service.PagamentoService;
import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jwt.SignedJWT;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.annotation.DirtiesContext;
import tools.jackson.databind.JsonNode;

/**
 * SPEC 4.10, do lado da central: a sala que para, demora ou perde a resposta, e o pagamento que se esclarece depois. Usa as 50
 * conexões do produto: 20 pagamentos podem prender uma cada, e com menos do que isso o resto pararia. No fim, devolve todas.
 */
@SpringBootTest(properties = "spring.datasource.hikari.maximum-pool-size=50")
@DirtiesContext
class SalasTests extends PorteiroTeste {

    private static final Duration ANTES_DA_ENTRADA = Duration.ofMillis(4500);

    @Autowired
    private PagamentoService pagamentos;

    private void esclarece(String pessoa) {
        passamCincoSegundos(pessoa);
        SALAS.encerrar(Modo.NORMAL);
        pagamentos.esclareceOsSemResposta();
    }

    /** O histórico desta pessoa e deste evento, com o motivo. */
    private List<String> motivos(String pessoa, String evento) throws Exception {
        List<String> achados = new ArrayList<>();
        historicoDe(pessoa).forEach(l -> {
            if (evento.equals(l.path("evento").asString())) {
                achados.add(l.path("motivo").asString());
            }
        });
        return achados;
    }

    private JsonNode corpo(MockHttpServletResponse resposta, int codigo) throws Exception {
        assertThat(resposta.getStatus()).as(resposta.getContentAsString()).isEqualTo(codigo);
        return json.readTree(resposta.getContentAsString());
    }

    private MockHttpServletResponse bloqueiaPeloPainel(String pessoa) throws Exception {
        return envia("/api/bloqueios", "{\"tipo\":\"pessoa\",\"alvo\":\"" + pessoa + "\",\"motivo\":\"Computador perdido\"}", "diego", "seguranca");
    }

    @Test
    void aProvaSoServeParaUmaSalaPorPoucoTempoEConfereComAChavePublica() throws Exception {
        String publicas = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/interno/chaves"))
                .andReturn().getResponse().getContentAsString();
        assertThat(publicas).doesNotContain("\"d\"");
        chama(gerente(pessoaNova("bruno")), "consultar_pedido", Map.of("pedido", 120));

        SignedJWT prova = SignedJWT.parse(SALAS.ultimaProva());

        var chave = JWKSet.parse(publicas).getKeyByKeyId(prova.getHeader().getKeyID()).toECKey();
        assertThat(prova.verify(new ECDSAVerifier(chave))).isTrue();
        assertThat(prova.getJWTClaimsSet().getIssuer()).isEqualTo("central");
        assertThat(prova.getJWTClaimsSet().getAudience()).containsExactly("sala-pedidos");
        assertThat(prova.getJWTClaimsSet().getExpirationTime().toInstant()).isBefore(Instant.now().plusSeconds(31));
    }

    /** Mais gente do que conexões do banco: se a espera prendesse conexão, o painel e a consulta parariam junto. */
    @Test
    void salaDeReembolsosMudaNaoAtrapalhaAConsultaNemOPainel() throws Exception {
        SALAS.pagar(Modo.MUDA);
        SALAS.encerrar(Modo.MUDA);
        List<Callable<Duration>> tarefas = new ArrayList<>();
        for (int i = 0; i < 70; i++) {
            String pessoa = pessoaNova("p");
            long pedido = pedidoNovo("480.00");
            tarefas.add(() -> {
                Instant inicio = Instant.now();
                JsonNode resposta = reembolsa(gerente(pessoa), pedido, "50.00");
                assertThat(resultado(resposta)).isEqualTo("falhou");
                assertThat(mensagem(resposta)).contains("ente de novo com o mesmo id");
                return Duration.between(inicio, Instant.now());
            });
        }
        tarefas.add(() -> {
            Thread.sleep(500);
            Instant inicio = Instant.now();
            for (int i = 0; i < 10; i++) {
                assertThat(resultado(chama(gerente(pessoaNova("ana")), "consultar_pedido", Map.of("pedido", 120)))).isEqualTo("concluído");
                assertThat(painel("/api/historico", "carla", "auditoria").getStatus()).isEqualTo(200);
            }
            assertThat(Duration.between(inicio, Instant.now())).isLessThan(Duration.ofSeconds(2));
            return Duration.ZERO;
        });
        assertThat(juntas(tarefas)).allSatisfy(t -> assertThat(t).isLessThan(ANTES_DA_ENTRADA));
    }

    @ParameterizedTest
    @EnumSource(value = Modo.class, names = {"FORA", "MUDA", "LIXO"})
    void salaDePedidosSemRespostaDizTenteDeNovoEOutraFerramentaSegue(Modo modo) throws Exception {
        String bruno = pessoaNova("bruno");
        String aberta = solicitacaoNova(bruno, pedidoNovo("480.00"), "300.00");
        SALAS.consulta(modo);
        Instant inicio = Instant.now();

        JsonNode resposta = chama(gerente(bruno), "consultar_pedido", Map.of("pedido", 120));

        assertThat(resultado(resposta)).isEqualTo("falhou");
        assertThat(mensagem(resposta)).contains("Tente de novo");
        assertThat(Duration.between(inicio, Instant.now())).isLessThan(ANTES_DA_ENTRADA);
        assertThat(eventosDe(bruno)).startsWith("falhou", "permitido");
        assertThat(situacaoVistaPor(gerente(bruno), aberta)).isEqualTo("aguardando");
        assertThat(resultado(reembolsa(gerente(bruno), pedidoNovo("480.00"), "50.00"))).isEqualTo("falhou");
        // Sem saber o valor do pedido não se aprova, e ela continua lá para a próxima tentativa.
        assertThat(aprova(aberta).getStatus()).isEqualTo(503);
        assertThat(situacaoVistaPor(gerente(bruno), aberta)).isEqualTo("aguardando");
        assertThat(pagamentosDe(bruno)).isEmpty();
    }

    /** Caminho cruzado do SPEC. */
    @Test
    void semRespostaContaNoLimiteAteASalaDizerQueNaoPagou() throws Exception {
        String bruno = pessoaNova("bruno");
        long pedido = pedidoNovo("2400.00");
        SALAS.pagar(Modo.FORA);
        SALAS.encerrar(Modo.FORA);
        assertThat(resultado(reembolsa(gerente(bruno), pedido, "150.00"))).isEqualTo("falhou");
        SALAS.pagar(Modo.NORMAL);

        nega(solicitacaoNova(bruno, pedido, "150.00"), null);
        esclarece(bruno);

        assertThat(situacoesDosPagamentos(bruno)).containsExactly("nao_pago");
        assertThat(motivos(bruno, "falhou")).singleElement().asString().startsWith("nada foi pago");
        assertThat(resultado(reembolsa(gerente(bruno), pedido, "150.00"))).isEqualTo("concluído");
    }

    @Test
    void semRespostaTambemContaNoLimiteDoDia() throws Exception {
        String bruno = pessoaNova("bruno");
        SALAS.pagar(Modo.FORA);
        SALAS.encerrar(Modo.FORA);
        for (int i = 0; i < 5; i++) {
            assertThat(resultado(reembolsa(gerente(bruno), pedidoNovo("480.00"), "200.00"))).isEqualTo("falhou");
        }
        assertThat(resultado(reembolsa(gerente(bruno), pedidoNovo("480.00"), "10.00"))).isEqualTo("aguardando");
    }

    /** Caminho cruzado do SPEC. */
    @Test
    void bloqueadoComPagamentoSemRespostaEEncerradoENaoPago() throws Exception {
        String bruno = pessoaNova("bruno");
        SALAS.pagar(Modo.FORA);
        SALAS.encerrar(Modo.FORA);
        reembolsa(gerente(bruno), pedidoNovo("480.00"), "50.00");
        SALAS.pagar(Modo.NORMAL);
        assertThat(bloqueiaPeloPainel(bruno).getStatus()).isLessThan(300);

        esclarece(bruno);

        UUID id = pagamentosDe(bruno).getFirst();
        assertThat(SALAS.encerrou(id)).isTrue();
        assertThat(SALAS.ordensDePagar(List.of(id))).isZero();
        assertThat(reembolsosPagos(bruno)).isZero();
        assertThat(eventosDe(bruno)).containsExactly("falhou", "permitido");
    }

    @Test
    void depoisDos5SegundosARepeticaoEsclareceEDecideDeNovo() throws Exception {
        String bruno = pessoaNova("bruno");
        Map<String, Object> campos = reembolso(pedidoNovo("480.00"), 50, "x");
        SALAS.pagar(Modo.FORA);
        SALAS.encerrar(Modo.FORA);
        chama(gerente(bruno), "reembolsar_pedido", campos);
        passamCincoSegundos(bruno);
        assertThat(resultado(chama(gerente(bruno), "reembolsar_pedido", campos))).isEqualTo("falhou");
        assertThat(situacoesDosPagamentos(bruno)).containsExactly("em_andamento");

        SALAS.tudoNormal();
        // O valor do pedido já é conhecido: nem a outra sala parada atrapalha.
        SALAS.consulta(Modo.FORA);
        assertThat(resultado(chama(gerente(bruno), "reembolsar_pedido", campos))).isEqualTo("concluído");

        assertThat(situacoesDosPagamentos(bruno)).containsExactly("nao_pago", "pago");
        assertThat(reembolsosPagos(bruno)).isEqualTo(1);
        assertThat(mensagem(chama(gerente(bruno), "reembolsar_pedido", reembolso(pedidoNovo("480.00"), 50, "x")))).contains("este id já foi usado");
    }

    @Test
    void esclarecerEPagarNaMesmaChamadaRespondeAntesDeAEntradaDesistir() throws Exception {
        String bruno = pessoaNova("bruno");
        Map<String, Object> campos = reembolso(pedidoNovo("480.00"), 50, "x");
        SALAS.pagar(Modo.FORA);
        SALAS.encerrar(Modo.FORA);
        chama(gerente(bruno), "reembolsar_pedido", campos);
        passamCincoSegundos(bruno);
        SALAS.encerrar(Modo.NORMAL);
        SALAS.antesDeEncerrar(() -> dorme(1300)); // quase o máximo que a central espera, e depois o pagamento passa dele
        SALAS.pagar(Modo.MUDA);
        Instant inicio = Instant.now();

        assertThat(resultado(chama(gerente(bruno), "reembolsar_pedido", campos))).isEqualTo("falhou");

        assertThat(Duration.between(inicio, Instant.now())).isBetween(Duration.ofMillis(2700), ANTES_DA_ENTRADA);
        assertThat(situacoesDosPagamentos(bruno)).containsExactly("nao_pago", "em_andamento");
    }

    @Test
    void vinteRepeticoesDepoisDos5SegundosPagamUmaVezSo() throws Exception {
        for (Modo modo : List.of(Modo.FORA, Modo.PERDE_A_RESPOSTA)) {
            String bruno = gerenteConhecido();
            Map<String, Object> campos = reembolso(pedidoNovo("480.00"), 50, "x");
            SALAS.pagar(modo);
            SALAS.encerrar(Modo.FORA);
            chama(gerente(bruno), "reembolsar_pedido", campos);
            passamCincoSegundos(bruno);
            SALAS.tudoNormal();

            juntas(Collections.nCopies(20, () -> chama(gerente(bruno), "reembolsar_pedido", campos)));

            assertThat(resultado(chama(gerente(bruno), "reembolsar_pedido", campos))).as(modo.name()).isEqualTo("concluído");
            assertThat(reembolsosPagos(bruno)).as(modo.name()).isEqualTo(1);
        }
    }

    @Test
    void repeticaoRapidaEsperaAPrimeiraENuncaAEncerra() throws Exception {
        String bruno = gerenteConhecido();
        Map<String, Object> campos = reembolso(pedidoNovo("480.00"), 50, "x");
        SALAS.antesDePagar(() -> dorme(900));
        List<JsonNode> respostas = juntas(Collections.nCopies(5, () -> chama(gerente(bruno), "reembolsar_pedido", campos)));
        assertThat(respostas).extracting(PorteiroTeste::resultado).containsOnly("concluído");
        assertThat(SALAS.ordensDePagar(pagamentosDe(bruno))).isEqualTo(1);

        SALAS.tudoNormal();
        SALAS.pagar(Modo.FORA);
        Map<String, Object> outra = reembolso(pedidoNovo("480.00"), 50, "y");
        chama(gerente(bruno), "reembolsar_pedido", outra);
        SALAS.pagar(Modo.NORMAL);
        JsonNode rapida = chama(gerente(bruno), "reembolsar_pedido", outra);
        assertThat(mensagem(rapida)).startsWith("Ainda em andamento");
    }

    /** A decisão ficou gravada, e o programa morreu antes de mandar ou de ouvir a resposta. */
    @Test
    void oQueFicouNoMeioQuandoACentralParouSeEsclareceDepois() throws Exception {
        String bruno = pessoaNova("bruno");
        reembolsa(gerente(bruno), pedidoNovo("480.00"), "50.00");
        reembolsa(gerente(bruno), pedidoNovo("480.00"), "60.00");
        List<UUID> ids = pagamentosDe(bruno);
        // O segundo a sala nunca viu.
        banco().sql("update pagamentos set id = gen_random_uuid() where id = :id").param("id", ids.get(1)).update();
        banco().sql("update pagamentos set situacao = 'em_andamento', resolvido_em = null where pessoa = :p").param("p", bruno).update();

        passamCincoSegundos(bruno);
        juntas(Collections.nCopies(8, () -> {
            pagamentos.esclareceOsSemResposta();
            return null;
        }));

        assertThat(situacoesDosPagamentos(bruno)).containsExactly("pago", "nao_pago");
        // Um "concluído" para cada pago na hora, e mais um para o esclarecido.
        assertThat(eventosDe(bruno)).filteredOn("concluido"::equals).hasSize(3);
        assertThat(motivos(bruno, "falhou")).hasSize(1);
    }

    @Test
    void oRecemMandadoNaoSeEsclarece() throws Exception {
        String bruno = pessoaNova("bruno");
        SALAS.pagar(Modo.FORA);
        reembolsa(gerente(bruno), pedidoNovo("480.00"), "50.00");

        pagamentos.esclareceOsSemResposta();

        assertThat(situacoesDosPagamentos(bruno)).containsExactly("em_andamento");
        assertThat(SALAS.encerrou(pagamentosDe(bruno).getFirst())).isFalse();
    }

    @Test
    void aSalaQueRecusaPorPassarDoPedidoNaoPagaEODizNoHistorico() throws Exception {
        String bruno = pessoaNova("bruno");
        long pedido = pedidoNovo("480.00");
        // A sala sabe de um pagamento que a central não conhece.
        SALAS.jaPagou(UUID.randomUUID(), pedido, new BigDecimal("450.00"));
        assertThat(resultado(reembolsa(gerente(bruno), pedido, "50.00"))).isEqualTo("falhou");
        assertThat(motivos(bruno, "falhou")).containsExactly("nada foi pago: a sala recusou, porque passa do valor do pedido");
    }

    /** O bloqueio entra na mesma transação que grava a decisão: é o instante exato entre decidir e pagar. */
    @Test
    void bloqueioEntreADecisaoEAOrdemNadaSai() throws Exception {
        String bruno = gerenteConhecido();
        String marta = gerenteConhecido();
        String elisa = pessoaNova("elisa");
        String daMarta = solicitacaoNova(marta, pedidoNovo("480.00"), "300.00");
        String daMarta2 = solicitacaoNova(marta, pedidoNovo("480.00"), "300.00");
        aoDecidirBloqueia(bruno, bruno);
        try {
            JsonNode resposta = reembolsa(gerente(bruno), pedidoNovo("480.00"), "50.00");
            assertThat(resultado(resposta)).isEqualTo("falhou");
            aoDecidirBloqueia(marta, elisa);
            JsonNode recusa = corpo(envia("/api/solicitacoes/" + daMarta + "/aprovar", null, elisa, "direcao"), 409);
            assertThat(recusa.path("situacao").asString()).isEqualTo("aguardando");
            aoDecidirBloqueia(marta, marta);
            assertThat(corpo(aprova(daMarta2), 409).path("situacao").asString()).isEqualTo("cancelada");
        } finally {
            banco().sql("drop trigger if exists teste_bloqueia on pagamentos").update();
        }
        for (String pessoa : List.of(bruno, marta)) {
            assertThat(SALAS.ordensDePagar(pagamentosDe(pessoa))).isZero();
            assertThat(situacoesDosPagamentos(pessoa)).containsOnly("nao_pago");
            assertThat(motivos(pessoa, "falhou")).allSatisfy(m -> assertThat(m).startsWith("nada foi pago").contains("está com bloqueio da segurança"));
        }
    }

    private void aoDecidirBloqueia(String quemPede, String quem) {
        banco().sql("""
                create or replace function teste_bloqueia() returns trigger language plpgsql security definer as $$ begin
                    if new.pessoa = '%s' then
                        insert into bloqueios (id, tipo, alvo, motivo, bloqueado_por, bloqueado_em)
                        values (gen_random_uuid(), 'pessoa', '%s', 'teste', 'diego', clock_timestamp());
                    end if;
                    return new;
                end $$""".formatted(quemPede, quem)).update();
        banco().sql("create or replace trigger teste_bloqueia after insert on pagamentos for each row execute function teste_bloqueia()").update();
    }

    @Test
    void bloqueioEnquantoSePerguntaPeloPedidoNadaEDecidido() throws Exception {
        String bruno = gerenteConhecido();
        SALAS.antesDeConsultar(() -> bloqueia("pessoa", bruno));
        assertThat(mensagem(reembolsa(gerente(bruno), pedidoNovo("480.00"), "50.00"))).isEqualTo("você está bloqueado pela segurança");
        assertThat(pagamentosDe(bruno)).isEmpty();
    }

    @Test
    void oBloqueioEsperaOPagamentoQueJaSaiu() throws Exception {
        String bruno = gerenteConhecido();
        AtomicReference<CompletableFuture<Integer>> bloqueio = new AtomicReference<>();
        List<Boolean> terminouAntes = Collections.synchronizedList(new ArrayList<>());
        SALAS.antesDePagar(() -> {
            bloqueio.set(CompletableFuture.supplyAsync(() -> {
                try {
                    return bloqueiaPeloPainel(bruno).getStatus();
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }));
            dorme(500);
            terminouAntes.add(bloqueio.get().isDone());
        });
        assertThat(resultado(reembolsa(gerente(bruno), pedidoNovo("480.00"), "50.00"))).isEqualTo("concluído");
        assertThat(bloqueio.get().get()).isLessThan(300);
        assertThat(terminouAntes).containsExactly(false);
    }

    /** Caminho cruzado do SPEC. */
    @Test
    void aprovadoSemConfirmacaoViraConcluidoSozinho() throws Exception {
        String bruno = pessoaNova("bruno");
        Map<String, Object> campos = reembolso(pedidoNovo("480.00"), 300, "x");
        String id = chama(gerente(bruno), "reembolsar_pedido", campos).path("solicitacao").asString();
        SALAS.pagar(Modo.PERDE_A_RESPOSTA);
        SALAS.encerrar(Modo.FORA);

        JsonNode feita = corpo(aprova(id), 200);

        assertThat(feita.path("mensagem").asString()).isEqualTo("Aprovado. O pagamento ainda não foi confirmado");
        assertThat(feita.path("situacao").asString()).isEqualTo("aprovada");
        assertThat(situacaoVistaPor(gerente(bruno), id)).isEqualTo("aprovada");
        assertThat(corpo(aprova(id), 409).path("detail").asString()).isEqualTo("Esta solicitação já foi aprovada. O pagamento ainda não foi confirmado.");
        JsonNode repetida = chama(gerente(bruno), "reembolsar_pedido", campos);
        assertThat(resultado(repetida)).isEqualTo("aprovada");
        assertThat(repetida.path("solicitacao").asString()).isEqualTo(id);

        esclarece(bruno);

        assertThat(situacaoVistaPor(gerente(bruno), id)).isEqualTo("concluída");
        assertThat(resultado(chama(gerente(bruno), "reembolsar_pedido", campos))).isEqualTo("concluído");
        assertThat(reembolsosPagos(bruno)).isEqualTo(1);
        assertThat(banco().sql("select resolvida_por from solicitacoes where id = :id::uuid").param("id", id).query(String.class).single()).isEqualTo("elisa");
    }

    @Test
    void aprovadoENaoPagoVoltaAAguardarComOPrazoDeAntesECadaAprovacaoMostraOSeuResultado() throws Exception {
        String bruno = pessoaNova("bruno");
        String id = solicitacaoNova(bruno, pedidoNovo("480.00"), "300.00");
        Instant prazo = prazoDe(id);
        SALAS.pagar(Modo.FORA);
        SALAS.encerrar(Modo.FORA);
        corpo(aprova(id), 200);
        esclarece(bruno);

        assertThat(situacaoVistaPor(gerente(bruno), id)).isEqualTo("aguardando");
        assertThat(prazoDe(id)).isEqualTo(prazo);

        SALAS.encerrar(Modo.FORA);
        corpo(aprova(id), 200);
        banco().sql("alter table historico disable trigger user").update();
        banco().sql("update historico set quando = quando - interval '61 seconds' where solicitacao_id = :id::uuid").param("id", id).update();
        banco().sql("alter table historico enable trigger user").update();
        assertThat(desconhecidos(id)).containsExactly(false, true);

        SALAS.pagar(Modo.NORMAL);
        esclarece(bruno);
        assertThat(desconhecidos(id)).containsExactly(false, false);
        assertThat(corpo(aprova(id), 200).path("situacao").asString()).isEqualTo("concluida");
        assertThat(situacoesDosPagamentos(bruno)).containsExactly("nao_pago", "nao_pago", "pago");
        assertThat(reembolsosPagos(bruno)).isEqualTo(1);
    }

    private Instant prazoDe(String id) {
        return banco().sql("select vence_em from solicitacoes where id = :id::uuid").param("id", id)
                .query((r, n) -> r.getObject(1, java.time.OffsetDateTime.class).toInstant()).single();
    }

    /** O aviso de cada "aprovado", do mais antigo ao mais novo. */
    private List<Boolean> desconhecidos(String solicitacao) throws Exception {
        long linha = banco().sql("select max(id) from historico where solicitacao_id = :id::uuid").param("id", solicitacao).query(Long.class).single();
        List<Boolean> avisos = new ArrayList<>();
        json.readTree(painel("/api/historico/" + linha, "carla", "auditoria").getContentAsString()).forEach(l -> {
            if ("aprovado".equals(l.path("evento").asString())) {
                avisos.add(l.path("resultadoDesconhecido").asBoolean());
            }
        });
        return avisos;
    }

    @Test
    void aprovadoENaoPagoDepoisDoPrazoEstaVencido() throws Exception {
        String bruno = pessoaNova("bruno");
        String id = solicitacaoNova(bruno, pedidoNovo("480.00"), "300.00");
        SALAS.pagar(Modo.FORA);
        SALAS.encerrar(Modo.FORA);
        corpo(aprova(id), 200);
        vence(id);
        assertThat(situacaoVistaPor(gerente(bruno), id)).isEqualTo("aprovada");
        esclarece(bruno);
        assertThat(situacaoVistaPor(gerente(bruno), id)).isEqualTo("vencida");
    }

    @Test
    void aprovadoENaoPagoComBloqueioNoMeioECanceladoMesmoJaDesbloqueado() throws Exception {
        String bruno = pessoaNova("bruno");
        String id = solicitacaoNova(bruno, pedidoNovo("480.00"), "300.00");
        SALAS.pagar(Modo.FORA);
        SALAS.encerrar(Modo.FORA);
        corpo(aprova(id), 200);
        assertThat(bloqueiaPeloPainel(bruno).getStatus()).isLessThan(300);
        desbloqueia(bruno);

        esclarece(bruno);

        assertThat(situacaoVistaPor(gerente(bruno), id)).isEqualTo("cancelada");
        assertThat(motivos(bruno, "cancelado")).containsExactly("Cancelada pelo bloqueio da pessoa " + bruno);
        assertThat(aprova(id).getStatus()).isEqualTo(409);
        assertThat(reembolsosPagos(bruno)).isZero();
    }

    /** Sorteia o que as salas fazem de errado, e confere pela sala, que é de onde o dinheiro sai. */
    @Test
    void emQualquerSequenciaDeFalhasNadaPassaDoLimiteNemEPagoDuasVezes() throws Exception {
        long semente = System.nanoTime();
        Random sorteio = new Random(semente);
        List<Modo> modos = List.of(Modo.NORMAL, Modo.NORMAL, Modo.FORA, Modo.PERDE_A_RESPOSTA, Modo.LIXO);
        for (int rodada = 0; rodada < 6; rodada++) {
            String[] pessoas = {pessoaNova("a"), pessoaNova("b")};
            long[] pedidos = {pedidoNovo("2400.00"), pedidoNovo("450.00")};
            List<String> abertas = new ArrayList<>();
            for (int passo = 0; passo < 30; passo++) {
                String onde = "semente " + semente + ", rodada " + rodada + ", passo " + passo;
                SALAS.pagar(modos.get(sorteio.nextInt(modos.size())));
                SALAS.encerrar(modos.get(sorteio.nextInt(modos.size())));
                String pessoa = pessoas[sorteio.nextInt(2)];
                switch (sorteio.nextInt(4)) {
                    case 0 -> {
                        if (!abertas.isEmpty()) {
                            aprova(abertas.get(sorteio.nextInt(abertas.size())));
                        }
                    }
                    case 1 -> pagamentos.esclareceOsSemResposta();
                    default -> {
                        BigDecimal valor = BigDecimal.valueOf(1 + sorteio.nextInt(30_000), 2);
                        JsonNode r = chama(gerente(pessoa), "reembolsar_pedido", reembolso(pedidos[sorteio.nextInt(2)], valor, "id" + sorteio.nextInt(100)));
                        if (r.has("solicitacao")) {
                            abertas.add(r.path("solicitacao").asString());
                        }
                    }
                }
                passamCincoSegundos(pessoas[0]);
                passamCincoSegundos(pessoas[1]);
                confere(pessoas, pedidos, onde);
            }
            esclarece(pessoas[0]);
            esclarece(pessoas[1]);
            for (String pessoa : pessoas) {
                // No fim, a central e a sala contam a mesma história.
                List<UUID> pagos = banco().sql("select id from pagamentos where pessoa = :p and situacao = 'pago'").param("p", pessoa).query(UUID.class).list();
                assertThat(situacoesDosPagamentos(pessoa)).as("semente " + semente).doesNotContain("em_andamento");
                assertThat(new HashSet<>(pagos)).as("semente " + semente)
                        .isEqualTo(new HashSet<>(pagamentosDe(pessoa).stream().filter(SALAS::pagou).toList()));
            }
        }
    }

    private void confere(String[] pessoas, long[] pedidos, String onde) {
        for (long pedido : pedidos) {
            assertThat(SALAS.pagoNoPedido(pedido)).as(onde).isLessThanOrEqualTo(SALAS.valorDoPedido(pedido).min(new BigDecimal("1000")));
        }
        for (String pessoa : pessoas) {
            List<String> chamadas = banco().sql("select id, id_chamada from pagamentos where pessoa = :p").param("p", pessoa)
                    .query((r, n) -> SALAS.pagou(r.getObject(1, UUID.class)) ? r.getString(2) : null).list().stream().filter(java.util.Objects::nonNull).toList();
            assertThat(chamadas).as(onde).doesNotHaveDuplicates();
        }
    }

    private static void dorme(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
