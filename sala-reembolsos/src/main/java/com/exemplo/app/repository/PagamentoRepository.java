package com.exemplo.app.repository;

import com.exemplo.app.model.Pagamento;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Só inclui e lê. O banco recusa mudar ou apagar. */
@Repository
public class PagamentoRepository {

    /** O que ficou registrado para um id. Encerrado não tem pedido nem valor. */
    public record Registro(boolean pago, Long pedido, BigDecimal valor) {
    }

    private static final int PEDIDO = 1;

    private final JdbcClient banco;

    PagamentoRepository(JdbcClient banco) {
        this.banco = banco;
    }

    /** Um pagamento por vez em cada pedido, até o fim da transação: a soma lida continua valendo na hora de incluir. */
    public void travaPedido(long pedido) {
        banco.sql("select pg_advisory_xact_lock(:qual, hashint8(:pedido))").param("qual", PEDIDO).param("pedido", pedido).query((r, n) -> n).list();
    }

    public Optional<Registro> busca(UUID id) {
        return banco.sql("select resultado = 'pago' as pago, pedido, valor from pagamentos where id = :id").param("id", id)
                .query((r, n) -> new Registro(r.getBoolean("pago"), r.getObject("pedido", Long.class), r.getBigDecimal("valor"))).optional();
    }

    public BigDecimal somaPaga(long pedido) {
        return banco.sql("select coalesce(sum(valor), 0) from pagamentos where pedido = :pedido and resultado = 'pago'").param("pedido", pedido)
                .query(BigDecimal.class).single();
    }

    /** Falso quando o id já tem registro. Se outra transação o está incluindo agora, espera ela terminar para saber. */
    public boolean incluiPago(Pagamento p) {
        return banco.sql("insert into pagamentos (id, pedido, valor, resultado) values (:id, :pedido, :valor, 'pago') on conflict (id) do nothing")
                .param("id", p.id()).param("pedido", p.pedido()).param("valor", p.valor()).update() == 1;
    }

    public void incluiEncerrado(UUID id) {
        banco.sql("insert into pagamentos (id, resultado) values (:id, 'encerrado') on conflict (id) do nothing").param("id", id).update();
    }
}
