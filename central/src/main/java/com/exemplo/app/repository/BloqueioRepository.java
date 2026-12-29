package com.exemplo.app.repository;

import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class BloqueioRepository {

    public record Ativo(String tipo, String alvo) {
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
}
