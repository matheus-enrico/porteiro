package com.exemplo.app.repository;

import com.exemplo.app.model.GastoDoDia;
import com.exemplo.app.model.Quem;
import com.exemplo.app.model.SomaDoDia;
import com.exemplo.app.model.Uso;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Os gastos com o modelo: uma linha por chamada e uma por pessoa e dia. As duas mudam na mesma transação. */
@Repository
public class GastoRepository {

    private record Reservado(String pessoa, LocalDate dia, int tokens) {
    }

    private final JdbcClient banco;

    GastoRepository(JdbcClient banco) {
        this.banco = banco;
    }

    /** Falso quando não cabe no teto. O banco soma e confere com a linha do dia travada: chamadas juntas entram uma de cada vez. */
    public boolean somaSeCouber(String pessoa, LocalDate dia, int tokens, int teto) {
        return banco.sql("""
                insert into gastos_do_dia (pessoa, dia, tokens, chamadas, sem_acerto) select :pessoa, :dia, :tokens, 1, 1 where :tokens <= :teto
                on conflict (pessoa, dia) do update set tokens = gastos_do_dia.tokens + excluded.tokens, chamadas = gastos_do_dia.chamadas + 1,
                sem_acerto = gastos_do_dia.sem_acerto + 1 where gastos_do_dia.tokens + excluded.tokens <= :teto""")
                .param("pessoa", pessoa).param("dia", dia).param("tokens", tokens).param("teto", teto).update() == 1;
    }

    /** Falso quando o id já foi usado. */
    public boolean reserva(UUID id, Quem quem, LocalDate dia, String modelo, int tokens, Instant agora) {
        return banco.sql("""
                insert into gastos (id, pessoa, dia, ia, modelo, reservados, situacao, criado_em)
                values (:id, :pessoa, :dia, :ia, :modelo, :tokens, 'reservado', :agora) on conflict (id) do nothing""")
                .param("id", id).param("pessoa", quem.pessoa()).param("dia", dia).param("ia", quem.ia()).param("modelo", modelo).param("tokens", tokens)
                .param("agora", agora.atOffset(ZoneOffset.UTC)).update() == 1;
    }

    /** Troca a reserva pelo gasto real. Falso quando ela já tinha sido trocada, ou nunca existiu: aí nada muda. */
    public boolean acerta(UUID id, Uso uso, Instant agora) {
        Optional<Reservado> reservado = banco.sql("""
                update gastos set situacao = 'acertado', tokens_entrada = :entrada, tokens_saida = :saida, total = :total, acertado_em = :agora
                where id = :id and situacao = 'reservado' returning pessoa, dia, reservados""")
                .param("id", id).param("entrada", uso.entrada()).param("saida", uso.saida()).param("total", uso.total())
                .param("agora", agora.atOffset(ZoneOffset.UTC))
                .query((r, n) -> new Reservado(r.getString("pessoa"), r.getObject("dia", LocalDate.class), r.getInt("reservados"))).optional();
        reservado.ifPresent(r -> banco.sql("""
                update gastos_do_dia set tokens = tokens - :reservados + :total, sem_acerto = sem_acerto - 1 where pessoa = :pessoa and dia = :dia""")
                .param("reservados", r.tokens()).param("total", uso.total()).param("pessoa", r.pessoa()).param("dia", r.dia()).update());
        return reservado.isPresent();
    }

    public boolean existe(UUID id) {
        return banco.sql("select exists (select 1 from gastos where id = :id)").param("id", id).query(Boolean.class).single();
    }

    /** O dia de uma pessoa. Vazio quando ela ainda não usou o modelo. */
    public Optional<GastoDoDia> doDia(String pessoa, LocalDate dia) {
        return banco.sql("select g.*, null as nome, null as equipe from gastos_do_dia g where pessoa = :pessoa and dia = :dia")
                .param("pessoa", pessoa).param("dia", dia).query(GastoRepository::linha).optional();
    }

    public SomaDoDia somaDe(LocalDate dia) {
        return banco.sql("select coalesce(sum(tokens), 0) as tokens, count(*) as pessoas from gastos_do_dia where dia = :dia").param("dia", dia)
                .query((r, n) -> new SomaDoDia(r.getLong("tokens"), r.getInt("pessoas"))).single();
    }

    /** Do dia mais novo ao mais antigo. {@code pessoa} nula é todo mundo. */
    public List<GastoDoDia> pagina(LocalDate desde, String pessoa, long pula, int quantos) {
        return banco.sql("""
                select g.*, coalesce(p.nome, g.pessoa) as nome, p.equipe from gastos_do_dia g left join pessoas p on p.pessoa = g.pessoa
                where g.dia >= :desde and (:pessoa::text is null or g.pessoa = :pessoa) order by g.dia desc, g.pessoa limit :quantos offset :pula""")
                .param("desde", desde).param("pessoa", pessoa, Types.VARCHAR).param("quantos", quantos).param("pula", pula)
                .query(GastoRepository::linha).list();
    }

    private static GastoDoDia linha(ResultSet r, int n) throws SQLException {
        return new GastoDoDia(r.getObject("dia", LocalDate.class), r.getString("pessoa"), r.getString("nome"), r.getString("equipe"),
                r.getLong("tokens"), r.getInt("chamadas"), r.getInt("sem_acerto"));
    }
}
