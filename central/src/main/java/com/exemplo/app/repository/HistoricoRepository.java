package com.exemplo.app.repository;

import com.exemplo.app.model.Etapa;
import com.exemplo.app.model.Linha;
import com.exemplo.app.model.Mudanca;
import com.exemplo.app.model.Quem;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Só inclui e lê. O banco recusa mudar ou apagar uma linha. */
@Repository
public class HistoricoRepository {

    /** O que a tela pede. Filtro nulo não filtra. {@code antes} e {@code depois} são ids de linha: um dos dois, ou nenhum. */
    public record Busca(Instant desde, Map<String, String> filtros, Long antes, Long depois, int quantas) {
    }

    // Os únicos nomes que entram no texto da consulta. O valor vai sempre como parâmetro.
    private static final List<String> COLUNAS = List.of("pessoa", "ia", "ferramenta", "evento");
    private static final int IAS_MAXIMAS = 1000;
    private static final String LINHAS = """
            select h.*, p.nome, h.evento in ('permitido', 'aprovado') and h.quando < :limite and case when h.pagamento_id is null
                then not exists (select 1 from historico r where r.chamada_id = h.chamada_id and r.evento in ('concluido', 'falhou', 'negado'))
                else not exists (select 1 from historico r where r.pagamento_id = h.pagamento_id and r.evento in ('concluido', 'falhou'))
                end as sem_resultado
            from historico h left join pessoas p on p.pessoa = h.pessoa
            """;

    private final JdbcClient banco;
    private final JsonMapper json;

    HistoricoRepository(JdbcClient banco, JsonMapper json) {
        this.banco = banco;
        this.json = json;
    }

    public void grava(Etapa etapa, Instant quando, String versao, int quantidade) {
        Quem quem = etapa.quem();
        banco.sql("""
                insert into historico (chamada_id, solicitacao_id, pagamento_id, quando, pessoa, equipe, ia, ferramenta, parametros, evento, motivo, versao_regras, quantidade, mudancas)
                values (:chamada, :solicitacao, :pagamento, :quando, :pessoa, :equipe, :ia, :ferramenta, :parametros::jsonb, :evento, :motivo, :versao, :quantidade, :mudancas::jsonb)""")
                .param("chamada", etapa.chamadaId(), Types.OTHER)
                .param("solicitacao", etapa.solicitacaoId(), Types.OTHER)
                .param("pagamento", etapa.pagamentoId(), Types.OTHER)
                .param("quando", data(quando))
                .param("pessoa", quem == null ? null : quem.pessoa(), Types.VARCHAR)
                .param("equipe", quem == null ? null : quem.equipe().orElse(null), Types.VARCHAR)
                .param("ia", quem == null ? null : quem.ia(), Types.VARCHAR)
                .param("ferramenta", etapa.ferramenta(), Types.VARCHAR)
                .param("parametros", json.writeValueAsString(etapa.parametros()))
                .param("evento", etapa.evento().nome())
                .param("motivo", etapa.motivo(), Types.VARCHAR)
                .param("versao", versao)
                .param("quantidade", quantidade)
                .param("mudancas", etapa.mudancas().isEmpty() ? null : json.writeValueAsString(etapa.mudancas()), Types.VARCHAR)
                .update();
    }

    /** O último resultado é "concluído". Um "falhou" depois dele deixa a dúvida de volta: a conexão pode ter caído com a ação já gravada. */
    public boolean terminouConcluida(UUID chamadaId) {
        return banco.sql("""
                select evento = 'concluido' from historico where chamada_id = :id and evento in ('concluido', 'falhou')
                order by quando desc, id desc limit 1""")
                .param("id", chamadaId).query(Boolean.class).optional().orElse(false);
    }

    /** As IAs de todas as linhas. Salta de uma para a próxima pelo índice: ler o ano inteiro para achar meia dúzia de nomes demoraria. */
    public List<String> ias() {
        return banco.sql("""
                with recursive nomes(ia) as (select min(ia) from historico
                    union all select (select min(h.ia) from historico h where h.ia > nomes.ia) from nomes where nomes.ia is not null)
                select ia from nomes where ia is not null limit :quantas""").param("quantas", IAS_MAXIMAS).query(String.class).list();
    }

    /** Sempre da mais nova para a mais antiga, também quando se volta uma página. */
    public List<Linha> busca(Busca busca, Instant limiteSemResultado) {
        Map<String, Object> valores = new HashMap<>(Map.of("limite", data(limiteSemResultado), "desde", data(busca.desde()), "quantas", busca.quantas()));
        StringBuilder sql = new StringBuilder(LINHAS).append("where h.quando >= :desde");
        for (String coluna : COLUNAS) {
            String valor = busca.filtros().get(coluna);
            if (valor != null) {
                sql.append(" and h.").append(coluna).append(" = :").append(coluna);
                valores.put(coluna, valor);
            }
        }
        boolean voltando = busca.depois() != null;
        if (voltando || busca.antes() != null) {
            sql.append(" and (h.quando, h.id) ").append(voltando ? ">" : "<").append(" (select quando, id from historico where id = :marco)");
            valores.put("marco", voltando ? busca.depois() : busca.antes());
        }
        sql.append(voltando ? " order by h.quando, h.id" : " order by h.quando desc, h.id desc").append(" limit :quantas");
        List<Linha> linhas = new ArrayList<>(banco.sql(sql.toString()).params(valores).query(this::linha).list());
        if (voltando) {
            Collections.reverse(linhas);
        }
        return linhas;
    }

    /** As etapas da mesma chamada ou da mesma solicitação que esta linha, na ordem em que aconteceram. Vazio se a linha não existe. */
    public List<Linha> caminho(long id, Instant limiteSemResultado) {
        return banco.sql(LINHAS + """
                where h.id = :id or h.chamada_id = (select chamada_id from historico where id = :id)
                or h.solicitacao_id = (select solicitacao_id from historico where id = :id)
                order by h.quando, h.id limit 100""")
                .param("limite", data(limiteSemResultado)).param("id", id).query(this::linha).list();
    }

    private Linha linha(ResultSet r, int n) throws SQLException {
        return new Linha(r.getLong("id"), r.getObject("chamada_id", UUID.class), r.getObject("solicitacao_id", UUID.class),
                r.getObject("quando", OffsetDateTime.class).toInstant(), r.getString("pessoa"), r.getString("nome"), r.getString("equipe"),
                r.getString("ia"), r.getString("ferramenta"), json.readValue(r.getString("parametros"), new TypeReference<>() {
                }), r.getString("evento"), r.getString("motivo"), r.getString("versao_regras"), r.getInt("quantidade"),
                r.getBoolean("sem_resultado"), mudancas(r.getString("mudancas")));
    }

    private List<Mudanca> mudancas(String guardadas) {
        return guardadas == null ? List.of() : json.readValue(guardadas, new TypeReference<>() {
        });
    }

    private static OffsetDateTime data(Instant instante) {
        return instante.atOffset(ZoneOffset.UTC);
    }
}
