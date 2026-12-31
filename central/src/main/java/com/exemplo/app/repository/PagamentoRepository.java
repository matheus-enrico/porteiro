package com.exemplo.app.repository;

import com.exemplo.app.model.Pagamento;
import com.exemplo.app.model.Pagamento.Situacao;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** O que a central mandou pagar. É com isto que ela confere os limites, sem perguntar à sala. */
@Repository
public class PagamentoRepository {

    private final JdbcClient banco;

    PagamentoRepository(JdbcClient banco) {
        this.banco = banco;
    }

    public void inclui(Pagamento p) {
        banco.sql("""
                insert into pagamentos (id, pedido, valor, valor_do_pedido, pessoa, equipe, ia, motivo, id_chamada, solicitacao_id, situacao, criado_em)
                values (:id, :pedido, :valor, :valorDoPedido, :pessoa, :equipe, :ia, :motivo, :idChamada, :solicitacao, :situacao, :criadoEm)""")
                .param("id", p.id()).param("pedido", p.pedido()).param("valor", p.valor()).param("valorDoPedido", p.valorDoPedido())
                .param("pessoa", p.pessoa()).param("equipe", p.equipe()).param("ia", p.ia()).param("motivo", p.motivo())
                .param("idChamada", p.idChamada()).param("solicitacao", p.solicitacaoId(), Types.OTHER).param("situacao", p.situacao().nome())
                .param("criadoEm", data(p.criadoEm())).update();
    }

    /** O mais novo desta chamada. Se há um em andamento ou pago, é ele: o banco só deixa um. */
    public Optional<Pagamento> ultimo(String pessoa, String idChamada) {
        return banco.sql("select * from pagamentos where pessoa = :pessoa and id_chamada = :id order by situacao = 'nao_pago', criado_em desc limit 1")
                .param("pessoa", pessoa).param("id", idChamada).query(PagamentoRepository::linha).optional();
    }

    public Situacao situacao(UUID id) {
        return Situacao.de(banco.sql("select situacao from pagamentos where id = :id").param("id", id).query(String.class).single());
    }

    /** Segura até o fim da transação. Vazio quando já se resolveu, ou quando outra transação está falando dele com a sala agora. */
    public Optional<Pagamento> seguraEmAndamento(UUID id) {
        return banco.sql("select * from pagamentos where id = :id and situacao = 'em_andamento' for update skip locked")
                .param("id", id).query(PagamentoRepository::linha).optional();
    }

    public void resolve(UUID id, Situacao como, Instant agora) {
        banco.sql("update pagamentos set situacao = :como, resolvido_em = :agora where id = :id and situacao = 'em_andamento'")
                .param("como", como.nome()).param("agora", data(agora)).param("id", id).update();
    }

    /** Os que ninguém respondeu, mandados antes disto. Em ordem sorteada: um que sempre falha não segura os outros. */
    public List<UUID> semResposta(Instant antes, int quantos) {
        return banco.sql("select id from pagamentos where situacao = 'em_andamento' and criado_em < :antes order by random() limit :quantos")
                .param("antes", data(antes)).param("quantos", quantos).query(UUID.class).list();
    }

    /** O que já foi pago deste pedido, ou ainda pode ter sido. */
    public BigDecimal somaDoPedido(long pedido) {
        return banco.sql("select coalesce(sum(valor), 0) from pagamentos where pedido = :pedido and situacao <> 'nao_pago'")
                .param("pedido", pedido).query(BigDecimal.class).single();
    }

    /**
     * O mesmo, com as solicitações abertas. Numa consulta só: um pagamento que se esclarece agora devolve a solicitação à fila, e em
     * duas consultas ele poderia não estar em nenhuma.
     */
    public BigDecimal somaComAbertas(long pedido, Instant agora) {
        return banco.sql("""
                select (select coalesce(sum(valor), 0) from pagamentos where pedido = :pedido and situacao <> 'nao_pago')
                     + (select coalesce(sum(valor), 0) from solicitacoes where pedido = :pedido and situacao = 'aguardando' and vence_em > :agora)""")
                .param("pedido", pedido).param("agora", data(agora)).query(BigDecimal.class).single();
    }

    /** Só os diretos: o que outra pessoa aprovou não conta no limite do dia. */
    public BigDecimal somaDiretaDesde(String pessoa, Instant desde) {
        return banco.sql("""
                select coalesce(sum(valor), 0) from pagamentos
                where pessoa = :pessoa and solicitacao_id is null and situacao <> 'nao_pago' and criado_em >= :desde""")
                .param("pessoa", pessoa).param("desde", data(desde)).query(BigDecimal.class).single();
    }

    private static Pagamento linha(ResultSet r, int n) throws SQLException {
        return new Pagamento(r.getObject("id", UUID.class), r.getLong("pedido"), r.getBigDecimal("valor"), r.getBigDecimal("valor_do_pedido"),
                r.getString("pessoa"), r.getString("equipe"), r.getString("ia"), r.getString("motivo"), r.getString("id_chamada"),
                r.getObject("solicitacao_id", UUID.class), Situacao.de(r.getString("situacao")), r.getObject("criado_em", OffsetDateTime.class).toInstant());
    }

    private static OffsetDateTime data(Instant instante) {
        return instante.atOffset(ZoneOffset.UTC);
    }
}
