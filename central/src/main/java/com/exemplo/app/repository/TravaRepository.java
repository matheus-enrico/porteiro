package com.exemplo.app.repository;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Travas que valem até o fim da transação, em todas as cópias da central. A ordem é sempre esta, para ninguém esperar em círculo:
 * bloqueios, pessoa, pedido, solicitação. Quem fala com a sala segura o pagamento e só depois a solicitação.
 */
@Repository
public class TravaRepository {

    private static final int BLOQUEIOS = 1;
    private static final int PESSOA = 2;
    private static final int PEDIDO = 3;

    private final JdbcClient banco;

    TravaRepository(JdbcClient banco) {
        this.banco = banco;
    }

    /** Toda ação entra por aqui, junto com as outras. Quem bloqueia pede a mesma trava só para si: espera as ações em curso e segura as novas. */
    public void acao() {
        banco.sql("select pg_advisory_xact_lock_shared(:qual, 0)").param("qual", BLOQUEIOS).query((r, n) -> n).list();
    }

    /** Quem bloqueia ou desbloqueia: nenhuma ação começa nem está no meio enquanto isto durar. */
    public void sozinho() {
        banco.sql("select pg_advisory_xact_lock(:qual, 0)").param("qual", BLOQUEIOS).query((r, n) -> n).list();
    }

    public void pessoa(String pessoa) {
        banco.sql("select pg_advisory_xact_lock(:qual, hashtext(:pessoa))").param("qual", PESSOA).param("pessoa", pessoa).query((r, n) -> n).list();
    }

    /** O número, porque o pedido mora na sala-pedidos. */
    public void pedido(long numero) {
        banco.sql("select pg_advisory_xact_lock(:qual, hashint8(:numero))").param("qual", PEDIDO).param("numero", numero).query((r, n) -> n).list();
    }
}
