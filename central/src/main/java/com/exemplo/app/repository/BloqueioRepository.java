package com.exemplo.app.repository;

import com.exemplo.app.model.Bloqueio;
import com.exemplo.app.model.TipoDeBloqueio;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class BloqueioRepository {

    public record Ativo(String tipo, String alvo) {
    }

    public record Feito(String tipo, String alvo, String por) {
    }

    private final JdbcClient banco;

    BloqueioRepository(JdbcClient banco) {
        this.banco = banco;
    }

    /** Os bloqueios ativos que atingem a chamada. {@code ia} e {@code ferramenta} podem ser nulos. */
    public List<Ativo> ativos(String pessoa, String ia, String ferramenta) {
        return banco.sql("""
                select tipo, alvo from bloqueios where desbloqueado_em is null
                and (tipo, alvo) in (('pessoa', :pessoa), ('ia', :ia), ('ferramenta', :ferramenta))""")
                .param("pessoa", pessoa).param("ia", ia, java.sql.Types.VARCHAR).param("ferramenta", ferramenta, java.sql.Types.VARCHAR)
                .query((r, n) -> new Ativo(r.getString("tipo"), r.getString("alvo"))).list();
    }

    /** O mesmo para várias ferramentas, numa consulta só. A lista não pode ser vazia. */
    public List<Ativo> ativosEntre(String pessoa, String ia, List<String> ferramentas) {
        return banco.sql("""
                select tipo, alvo from bloqueios where desbloqueado_em is null
                and ((tipo, alvo) in (('pessoa', :pessoa), ('ia', :ia)) or (tipo = 'ferramenta' and alvo in (:ferramentas)))""")
                .param("pessoa", pessoa).param("ia", ia).param("ferramentas", ferramentas)
                .query((r, n) -> new Ativo(r.getString("tipo"), r.getString("alvo"))).list();
    }

    /**
     * Quem fez o primeiro bloqueio que atinge esta chamada entre os dois instantes, mesmo que já não valha: desbloquear não traz de
     * volta o que ele cancelou.
     */
    public Optional<Feito> entre(String pessoa, String ia, String ferramenta, Instant desde, Instant ate) {
        return banco.sql("""
                select tipo, alvo, bloqueado_por from bloqueios where bloqueado_em >= :desde and bloqueado_em < :ate
                and (tipo, alvo) in (('pessoa', :pessoa), ('ia', :ia), ('ferramenta', :ferramenta)) order by bloqueado_em limit 1""")
                .param("desde", desde.atOffset(ZoneOffset.UTC)).param("ate", ate.atOffset(ZoneOffset.UTC))
                .param("pessoa", pessoa).param("ia", ia).param("ferramenta", ferramenta)
                .query((r, n) -> new Feito(r.getString("tipo"), r.getString("alvo"), r.getString("bloqueado_por"))).optional();
    }

    public int quantos() {
        return banco.sql("select count(*) from bloqueios where desbloqueado_em is null").query(Integer.class).single();
    }

    /** Os que valem agora, do mais novo ao mais antigo. */
    public List<Bloqueio> pagina(long pula, int quantas) {
        return banco.sql("""
                select b.id, b.tipo, b.alvo, coalesce(p.nome, b.alvo) as nome, p.equipe, b.motivo, coalesce(quem.nome, b.bloqueado_por) as quem, b.bloqueado_em
                from bloqueios b left join pessoas p on b.tipo = 'pessoa' and p.pessoa = b.alvo left join pessoas quem on quem.pessoa = b.bloqueado_por
                where b.desbloqueado_em is null order by b.bloqueado_em desc, b.id limit :quantas offset :pula""")
                .param("quantas", quantas).param("pula", pula)
                .query((r, n) -> new Bloqueio(r.getObject("id", UUID.class), r.getString("tipo"), r.getString("alvo"), r.getString("nome"), r.getString("equipe"),
                        r.getString("motivo"), r.getString("quem"), r.getObject("bloqueado_em", OffsetDateTime.class).toInstant())).list();
    }

    /** Falso quando o alvo já está bloqueado: o banco só aceita um bloqueio ativo por alvo. */
    public boolean grava(UUID id, TipoDeBloqueio tipo, String alvo, String motivo, String por, Instant agora) {
        return banco.sql("""
                insert into bloqueios (id, tipo, alvo, motivo, bloqueado_por, bloqueado_em) values (:id, :tipo, :alvo, :motivo, :por, :agora)
                on conflict (tipo, alvo) where desbloqueado_em is null do nothing""")
                .param("id", id).param("tipo", tipo.nome()).param("alvo", alvo).param("motivo", motivo).param("por", por)
                .param("agora", agora.atOffset(ZoneOffset.UTC)).update() == 1;
    }

    /** Falso quando ele já não valia. */
    public boolean solta(UUID id, String motivo, String por, Instant agora) {
        return banco.sql("""
                update bloqueios set desbloqueado_por = :por, desbloqueado_em = :agora, motivo_do_desbloqueio = :motivo
                where id = :id and desbloqueado_em is null""")
                .param("id", id).param("motivo", motivo).param("por", por).param("agora", agora.atOffset(ZoneOffset.UTC)).update() == 1;
    }

    /** O alvo de um bloqueio, valendo ou não. */
    public Optional<Ativo> alvoDe(UUID id) {
        return banco.sql("select tipo, alvo from bloqueios where id = :id").param("id", id)
                .query((r, n) -> new Ativo(r.getString("tipo"), r.getString("alvo"))).optional();
    }
}
