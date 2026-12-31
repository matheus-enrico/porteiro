package com.exemplo.app.repository;

import com.exemplo.app.model.Pessoa;
import com.exemplo.app.model.Quem;
import java.sql.Types;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Quem já usou o Porteiro, para mostrar o nome e sugerir enquanto se escreve. */
@Repository
public class PessoaRepository {

    private final JdbcClient banco;

    PessoaRepository(JdbcClient banco) {
        this.banco = banco;
    }

    /** Só escreve quando algo mudou: senão, chamadas da mesma pessoa esperariam umas pelas outras. */
    public void lembra(Quem quem) {
        banco.sql("""
                insert into pessoas (pessoa, nome, equipe) select :pessoa, :nome, :equipe
                where not exists (select 1 from pessoas where pessoa = :pessoa and nome = :nome and equipe is not distinct from :equipe)
                on conflict (pessoa) do update set nome = excluded.nome, equipe = excluded.equipe""")
                .param("pessoa", quem.pessoa()).param("nome", quem.nome()).param("equipe", quem.equipe().orElse(null), Types.VARCHAR).update();
    }

    public Optional<String> nomeDe(String pessoa) {
        return banco.sql("select nome from pessoas where pessoa = :pessoa").param("pessoa", pessoa).query(String.class).optional();
    }

    /** Até 5 cujo login, nome ou sobrenome começa assim. */
    public List<Pessoa> comecaCom(String texto) {
        return sugere(texto, false);
    }

    /** O mesmo, só entre quem já usou o modelo. */
    public List<Pessoa> quemGastouEComecaCom(String texto) {
        return sugere(texto, true);
    }

    private List<Pessoa> sugere(String texto, boolean soQuemGastou) {
        String literal = texto.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return banco.sql("""
                select pessoa, nome, equipe from pessoas
                where (pessoa ilike :comeca or nome ilike :comeca or nome ilike :meio)
                and (not :gastou or exists (select 1 from gastos_do_dia g where g.pessoa = pessoas.pessoa)) order by nome, pessoa limit 5""")
                .param("comeca", literal + "%").param("meio", "% " + literal + "%").param("gastou", soQuemGastou)
                .query((r, n) -> new Pessoa(r.getString("pessoa"), r.getString("nome"), r.getString("equipe"))).list();
    }
}
