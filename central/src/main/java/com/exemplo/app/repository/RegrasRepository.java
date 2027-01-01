package com.exemplo.app.repository;

import com.exemplo.app.model.Mudanca;
import com.exemplo.app.model.VersaoDasRegras;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** As versões das regras. Só inclui e lê: o banco recusa mudar ou apagar uma. */
@Repository
public class RegrasRepository {

    private static final TypeReference<List<Mudanca>> MUDANCAS = new TypeReference<>() {
    };
    private static final String VERSOES = """
            select v.*, coalesce(propos.nome, v.proposta_por) as quem_propos, coalesce(aprovou.nome, v.aprovada_por) as quem_aprovou
            from versoes_das_regras v left join pessoas propos on propos.pessoa = v.proposta_por left join pessoas aprovou on aprovou.pessoa = v.aprovada_por
            """;

    private final JdbcClient banco;
    private final JsonMapper json;

    RegrasRepository(JdbcClient banco, JsonMapper json) {
        this.banco = banco;
        this.json = json;
    }

    /** O número da que vale agora. Vazio só antes de a central iniciar pela primeira vez. */
    public Optional<Long> numeroAtual() {
        return banco.sql("select numero from versoes_das_regras order by numero desc limit 1").query(Long.class).optional();
    }

    public String conteudo(long numero) {
        return banco.sql("select conteudo from versoes_das_regras where numero = :numero").param("numero", numero).query(String.class).single();
    }

    /** O que o arquivo dizia da última vez que passou a valer. */
    public Optional<String> ultimoConteudoDoArquivo() {
        return banco.sql("select conteudo from versoes_das_regras where origem = 'arquivo' order by numero desc limit 1").query(String.class).optional();
    }

    public VersaoDasRegras versao(long numero) {
        return banco.sql(VERSOES + "where v.numero = :numero").param("numero", numero).query(this::linha).single();
    }

    /** Da mais nova para a mais antiga. */
    public List<VersaoDasRegras> pagina(long pula, int quantas) {
        return banco.sql(VERSOES + "order by v.numero desc limit :quantas offset :pula").param("quantas", quantas).param("pula", pula).query(this::linha).list();
    }

    /** Devolve o número dado pelo banco. {@code propostaId} é nulo quando veio do arquivo. As pessoas aqui são logins. */
    public long grava(VersaoDasRegras v, UUID propostaId) {
        return banco.sql("""
                insert into versoes_das_regras (resumo, conteudo, origem, proposta_id, proposta_por, aprovada_por, motivo, mudancas, desde)
                values (:resumo, :conteudo, :origem, :proposta, :propos, :aprovou, :motivo, :mudancas::jsonb, :desde) returning numero""")
                .param("resumo", v.resumo()).param("conteudo", v.conteudo()).param("origem", v.origem()).param("proposta", propostaId, Types.OTHER)
                .param("propos", v.propostaPor(), Types.VARCHAR).param("aprovou", v.aprovadaPor(), Types.VARCHAR).param("motivo", v.motivo())
                .param("mudancas", json.writeValueAsString(v.mudancas())).param("desde", v.desde().atOffset(ZoneOffset.UTC)).query(Long.class).single();
    }

    private VersaoDasRegras linha(ResultSet r, int n) throws SQLException {
        return new VersaoDasRegras(r.getLong("numero"), r.getString("resumo"), r.getString("conteudo"), r.getString("origem"), r.getString("quem_propos"),
                r.getString("quem_aprovou"), r.getString("motivo"), json.readValue(r.getString("mudancas"), MUDANCAS),
                r.getObject("desde", OffsetDateTime.class).toInstant());
    }
}
