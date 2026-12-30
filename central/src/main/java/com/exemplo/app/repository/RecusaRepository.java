package com.exemplo.app.repository;

import java.sql.Types;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** As recusas do minuto, contadas fora do histórico. */
@Repository
public class RecusaRepository {

    /** {@code pessoa} e {@code ia} só existem quando o crachá era bom. */
    public record Recusa(String motivo, String origem, String pessoa, String ia) {
    }

    public record Contagem(Recusa recusa, int quantidade) {
    }

    private final JdbcClient banco;

    RecusaRepository(JdbcClient banco) {
        this.banco = banco;
    }

    /** Soma uma e devolve quantas já foram neste minuto, desta origem e por este motivo. */
    public int soma(Recusa recusa, Instant minuto) {
        return banco.sql("""
                insert into recusas_no_minuto (minuto, motivo, origem, pessoa, ia, quantidade) values (:minuto, :motivo, :origem, :pessoa, :ia, 1)
                on conflict (minuto, motivo, origem) do update set quantidade = recusas_no_minuto.quantidade + 1 returning quantidade""")
                .param("minuto", minuto.atOffset(ZoneOffset.UTC)).param("motivo", recusa.motivo()).param("origem", recusa.origem())
                .param("pessoa", recusa.pessoa(), Types.VARCHAR).param("ia", recusa.ia(), Types.VARCHAR).query(Integer.class).single();
    }

    /** Tira da contagem os minutos que já fecharam. Com duas cópias da central, cada linha sai para uma só. */
    public List<Contagem> fecha(Instant antesDe) {
        return banco.sql("delete from recusas_no_minuto where minuto < :antes returning motivo, origem, pessoa, ia, quantidade")
                .param("antes", antesDe.atOffset(ZoneOffset.UTC))
                .query((r, n) -> new Contagem(new Recusa(r.getString("motivo"), r.getString("origem"), r.getString("pessoa"), r.getString("ia")),
                        r.getInt("quantidade")))
                .list();
    }
}
