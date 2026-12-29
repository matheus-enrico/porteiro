package com.exemplo.app.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.exemplo.app.PorteiroTeste;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class SequenciaDeAprovacoesTests extends PorteiroTeste {

    /** Sorteia pedidos, aprovações, recusas e vencimentos, e confere depois de cada passo o que tem de valer sempre. */
    @Test
    void emQualquerSequenciaNadaPassaDoLimiteNemEPagoDuasVezes() throws Exception {
        long semente = System.nanoTime();
        Random sorteio = new Random(semente);
        for (int rodada = 0; rodada < 6; rodada++) {
            String[] pessoas = {pessoaNova("a"), pessoaNova("b")};
            long[] pedidos = {pedidoNovo("2400.00"), pedidoNovo("450.00")};
            List<String> ids = new ArrayList<>();
            for (int passo = 0; passo < 25; passo++) {
                if (ids.isEmpty() || sorteio.nextInt(5) < 2) {
                    BigDecimal valor = BigDecimal.valueOf(1 + sorteio.nextInt(50_000), 2);
                    JsonNode r = chama(gerente(pessoas[sorteio.nextInt(2)]), "reembolsar_pedido", reembolso(pedidos[sorteio.nextInt(2)], valor, "id" + sorteio.nextInt(20)));
                    if (r.has("solicitacao")) {
                        ids.add(r.path("solicitacao").asString());
                    }
                } else {
                    mexe(ids.get(sorteio.nextInt(ids.size())), sorteio.nextInt(4));
                }
                confere(pedidos, "semente " + semente + ", rodada " + rodada + ", passo " + passo);
            }
        }
    }

    private void mexe(String id, int acao) throws Exception {
        switch (acao) {
            case 0 -> nega(id, null);
            case 1 -> vence(id);
            default -> aprova(id);
        }
    }

    private void confere(long[] pedidos, String onde) {
        for (long pedido : pedidos) {
            assertThat(conta("select coalesce(sum(r.valor), 0) <= least(p.valor, 1000) from pedidos p left join reembolsos r on r.pedido = p.numero "
                    + "where p.numero = :p group by p.valor", pedido)).as(onde).isTrue();
            // Concluída e paga andam sempre juntas, uma para uma.
            assertThat(conta("select count(*) = 0 from solicitacoes s full join reembolsos r on r.solicitacao_id = s.id "
                    + "where coalesce(s.pedido, r.pedido) = :p and (s.id is not null or r.solicitacao_id is not null) "
                    + "and (s.situacao = 'concluida') is distinct from (r.id is not null)", pedido)).as(onde).isTrue();
        }
    }

    private boolean conta(String sql, long pedido) {
        return banco().sql(sql).param("p", pedido).query(Boolean.class).single();
    }
}
