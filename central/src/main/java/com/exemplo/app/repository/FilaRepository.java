package com.exemplo.app.repository;

import com.exemplo.app.model.SolicitacaoNaFila;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** A leitura da tela de aprovações. Quem diz que venceu é o prazo, e não a rotina que marca. */
@Repository
public class FilaRepository {

    /** Quantas aguardam agora, e a soma delas. */
    public record Aguardando(int quantas, BigDecimal total) {
    }

    private final JdbcClient banco;

    FilaRepository(JdbcClient banco) {
        this.banco = banco;
    }

    public Aguardando aguardando(List<String> semEstas, Instant agora) {
        return banco.sql("""
                select count(*) as quantas, coalesce(sum(valor), 0) as total from solicitacoes
                where situacao = 'aguardando' and vence_em > :agora and equipe <> all (:sem::text[])""")
                .param("agora", data(agora)).param("sem", semEstas.toArray(String[]::new)).query((r, n) -> new Aguardando(r.getInt("quantas"), r.getBigDecimal("total"))).single();
    }

    /** As abertas, da que vence primeiro à última, e depois as encerradas desde {@code desde}, da mais nova à mais antiga. Sem as das equipes de {@code semEstas}. */
    public List<SolicitacaoNaFila> pagina(List<String> semEstas, Instant agora, Instant desde, long pula, int quantas) {
        return banco.sql("""
                select f.*, coalesce(quem.nome, f.pessoa) as nome, coalesce(outra.nome, f.resolvida_por) as nome_de_quem_resolveu
                from (select s.*, s.situacao = 'aguardando' and s.vence_em > :agora as aberta, coalesce(s.resolvida_em, s.vence_em) as encerrada_em
                      from solicitacoes s where coalesce(s.resolvida_em, s.vence_em) > :desde and s.equipe <> all (:sem::text[])) f
                left join pessoas quem on quem.pessoa = f.pessoa
                left join pessoas outra on outra.pessoa = f.resolvida_por
                order by f.aberta desc, case when f.aberta then f.vence_em end, f.encerrada_em desc, f.id limit :quantas offset :pula""")
                .param("sem", semEstas.toArray(String[]::new)).param("agora", data(agora)).param("desde", data(desde)).param("quantas", quantas).param("pula", pula).query(FilaRepository::linha).list();
    }

    private static SolicitacaoNaFila linha(ResultSet r, int n) throws SQLException {
        boolean aberta = r.getBoolean("aberta");
        String situacao = r.getString("situacao");
        return new SolicitacaoNaFila(r.getObject("id", UUID.class), r.getLong("pedido"), r.getBigDecimal("valor_do_pedido"), r.getBigDecimal("valor"),
                r.getString("motivo"), r.getString("porque"), r.getString("pessoa"), r.getString("nome"), r.getString("ia"),
                !aberta && "aguardando".equals(situacao) ? "vencida" : situacao, instante(r, "criada_em"), instante(r, "vence_em"),
                aberta ? null : instante(r, "encerrada_em"), r.getString("resolvida_por"), r.getString("nome_de_quem_resolveu"));
    }

    private static Instant instante(ResultSet r, String coluna) throws SQLException {
        return r.getObject(coluna, OffsetDateTime.class).toInstant();
    }

    private static OffsetDateTime data(Instant instante) {
        return instante.atOffset(ZoneOffset.UTC);
    }
}
