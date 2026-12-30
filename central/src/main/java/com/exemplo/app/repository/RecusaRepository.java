package com.exemplo.app.repository;

import com.exemplo.app.model.Recusas;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** As recusas do minuto, contadas fora do histórico. */
@Repository
public class RecusaRepository {

    private final JdbcClient banco;

    RecusaRepository(JdbcClient banco) {
        this.banco = banco;
    }

    /** Soma e devolve quantas já foram neste minuto, desta origem e por este motivo. */
    public int soma(Recusas r) {
        return banco.sql("""
                insert into recusas_no_minuto (minuto, motivo, origem, pessoa, ia, quantidade) values (:minuto, :motivo, :origem, :pessoa, :ia, :quantidade)
                on conflict (minuto, motivo, origem) do update set quantidade = recusas_no_minuto.quantidade + excluded.quantidade returning quantidade""")
                .param("minuto", data(r.minuto())).param("motivo", r.motivo()).param("origem", r.origem())
                .param("pessoa", r.pessoa(), Types.VARCHAR).param("ia", r.ia(), Types.VARCHAR).param("quantidade", r.quantidade())
                .query(Integer.class).single();
    }

    /** Tira da contagem os minutos que já fecharam. Com duas cópias da central, cada linha sai para uma só. */
    public List<Recusas> fecha(Instant antesDe) {
        return banco.sql("delete from recusas_no_minuto where minuto < :antes returning minuto, motivo, origem, pessoa, ia, quantidade")
                .param("antes", data(antesDe))
                .query((r, n) -> new Recusas(r.getObject("minuto", OffsetDateTime.class).toInstant(), r.getString("motivo"), r.getString("origem"),
                        r.getString("pessoa"), r.getString("ia"), r.getInt("quantidade")))
                .list();
    }

    /** Falso quando este envio já tinha chegado. Dois iguais ao mesmo tempo: o segundo espera o primeiro terminar. */
    public boolean envioNovo(UUID id, Instant agora) {
        return banco.sql("insert into envios_de_recusas (id, recebido_em) values (:id, :agora) on conflict do nothing")
                .param("id", id).param("agora", data(agora)).update() == 1;
    }

    public void esqueceEnvios(Instant antesDe) {
        banco.sql("delete from envios_de_recusas where recebido_em < :antes").param("antes", data(antesDe)).update();
    }

    private static OffsetDateTime data(Instant instante) {
        return instante.atOffset(ZoneOffset.UTC);
    }
}
