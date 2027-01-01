package com.exemplo.app.repository;

import com.exemplo.app.model.Mudanca;
import com.exemplo.app.model.Proposta;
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
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** As propostas de mudar as regras. O banco só deixa uma aguardando por vez, e só deixa mudar como ela terminou. */
@Repository
public class PropostaRepository {

    private static final TypeReference<List<Mudanca>> MUDANCAS = new TypeReference<>() {
    };
    private static final String PROPOSTAS = "select p.*, coalesce(q.nome, p.pessoa) as nome from propostas_de_regras p left join pessoas q on q.pessoa = p.pessoa ";

    private final JdbcClient banco;
    private final JsonMapper json;

    PropostaRepository(JdbcClient banco, JsonMapper json) {
        this.banco = banco;
        this.json = json;
    }

    /** Falso quando já há outra aguardando. Se a outra está sendo gravada neste instante, espera para saber. */
    public boolean grava(Proposta p) {
        return banco.sql("""
                insert into propostas_de_regras (id, partida, conteudo, mudancas, motivo, pessoa, equipe, situacao, criada_em)
                values (:id, :partida, :conteudo, :mudancas::jsonb, :motivo, :pessoa, :equipe, :situacao, :agora)
                on conflict ((true)) where situacao = 'aguardando' do nothing""")
                .param("id", p.id()).param("partida", p.partida()).param("conteudo", p.conteudo()).param("mudancas", json.writeValueAsString(p.mudancas()))
                .param("motivo", p.motivo()).param("pessoa", p.pessoa()).param("equipe", p.equipe()).param("situacao", p.situacao())
                .param("agora", p.criadaEm().atOffset(ZoneOffset.UTC)).update() == 1;
    }

    public Optional<Proposta> aberta() {
        return banco.sql(PROPOSTAS + "where p.situacao = 'aguardando'").query(this::linha).optional();
    }

    public boolean existe(UUID id) {
        return banco.sql("select exists (select 1 from propostas_de_regras where id = :id)").param("id", id).query(Boolean.class).single();
    }

    public Optional<Proposta> trava(UUID id) {
        return banco.sql(PROPOSTAS + "where p.id = :id for update of p").param("id", id).query(this::linha).optional();
    }

    /** {@code por} é nulo quando quem a encerrou não foi uma pessoa. Só muda a que ainda aguarda. */
    public void resolve(UUID id, String situacao, String por, String resposta, Instant agora) {
        int mudou = banco.sql("""
                update propostas_de_regras set situacao = :situacao, resolvida_por = :por, resposta = :resposta, resolvida_em = :agora
                where id = :id and situacao = 'aguardando'""")
                .param("id", id).param("situacao", situacao).param("por", por, Types.VARCHAR).param("resposta", resposta, Types.VARCHAR)
                .param("agora", agora.atOffset(ZoneOffset.UTC)).update();
        if (mudou != 1) {
            throw new IllegalStateException("a proposta " + id + " já não aguardava");
        }
    }

    private Proposta linha(ResultSet r, int n) throws SQLException {
        return new Proposta(r.getObject("id", UUID.class), r.getLong("partida"), r.getString("conteudo"), json.readValue(r.getString("mudancas"), MUDANCAS),
                r.getString("motivo"), r.getString("pessoa"), r.getString("nome"), r.getString("equipe"), r.getString("situacao"),
                r.getObject("criada_em", OffsetDateTime.class).toInstant());
    }
}
