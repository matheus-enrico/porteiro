package com.exemplo.app.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.exemplo.app.PorteiroTeste;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** A mesma central, iniciada com outro politicas.yaml. */
class OutrasRegrasTests extends PorteiroTeste {

    @DynamicPropertySource
    static void regras(DynamicPropertyRegistry propriedades) throws IOException {
        Path arquivo = Files.createTempFile("politicas", ".yaml");
        Files.writeString(arquivo, Files.readString(Path.of("politicas.yaml"))
                .replace("valor_direto: 200.00", "valor_direto: 100.00").replace("valor_com_aprovacao: 1000.00", "valor_com_aprovacao: 250.00"));
        propriedades.add("porteiro.politicas", arquivo::toString);
        usaBancoNovo(propriedades, "outras");
    }

    @Test
    void comLimiteDe100UmReembolsoDe150EsperaAprovacao() throws Exception {
        String bruno = pessoaNova("bruno");
        assertThat(resultado(reembolsa(gerente(bruno), pedidoNovo("480.00"), "150.00"))).isEqualTo("aguardando");
        assertThat(resultado(reembolsa(gerente(bruno), pedidoNovo("480.00"), "100.00"))).isEqualTo("concluído");
    }

    /** A solicitação nasceu quando até 1.000 € podiam ser aprovados. Agora o arquivo só deixa até 250 €. */
    @Test
    void naAprovacaoValeARegraNovaEOHistoricoMostraAsDuasVersoes() throws Exception {
        String bruno = pessoaNova("bruno");
        String id = UUID.randomUUID().toString();
        banco().sql("insert into solicitacoes (id, id_chamada, pedido, valor, valor_do_pedido, motivo, pessoa, equipe, ia, situacao, criada_em, vence_em) "
                + "values (:id::uuid, 'antes', :p, 300, 480, 'x', :b, 'gerencia', 'claude-code', 'aguardando', now(), now() + interval '30 minutes')")
                .param("id", id).param("p", pedidoNovo("480.00")).param("b", bruno).update();
        banco().sql("insert into historico (solicitacao_id, quando, pessoa, ia, ferramenta, evento, motivo, versao_regras) "
                + "values (:id::uuid, now(), :b, 'claude-code', 'reembolsar_pedido', 'aguardando', 'x', 'regra-antiga')").param("id", id).param("b", bruno).update();

        var resposta = aprova(id);

        assertThat(resposta.getStatus()).isEqualTo(409);
        assertThat(resposta.getContentAsString()).contains("passa de 250,00 € no pedido", "\"situacao\":\"negada\"");
        assertThat(reembolsosPagos(bruno)).isZero();
        long linha = historicoDe(bruno).get(0).path("id").asLong();
        var caminho = json.readTree(painel("/api/historico/" + linha, "carla", "auditoria").getContentAsString());
        assertThat(caminho).extracting(l -> l.path("evento").asString()).containsExactly("aguardando", "negado");
        assertThat(caminho.get(0).path("versaoRegras").asString()).isEqualTo("regra-antiga");
        assertThat(caminho.get(1).path("versaoRegras").asString()).hasSize(12).isNotEqualTo("regra-antiga");
    }
}
