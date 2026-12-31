package com.exemplo.app.repository;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Travas que valem até o fim da transação, em todas as cópias da central. A ordem é sempre esta, para ninguém esperar em círculo:
 * bloqueios, pessoa, pedido, solicitação. Quem fala com a sala segura o pagamento e só depois a solicitação.
 */
@Repository
public class TravaRepository {

    /** Diz, até o fim da transação, que ela já segura a trava das ações. */
    private static final class Segurando implements TransactionSynchronization {
    }

    private static final int BLOQUEIOS = 1;
    private static final int PESSOA = 2;
    private static final int PEDIDO = 3;

    private final JdbcClient banco;

    TravaRepository(JdbcClient banco) {
        this.banco = banco;
    }

    /** Toda ação entra por aqui, junto com as outras. Quem bloqueia ou muda as regras pede a mesma trava só para si: espera as ações em curso e segura as novas. */
    public void acao() {
        banco.sql("select pg_advisory_xact_lock_shared(:qual, 0)").param("qual", BLOQUEIOS).query((r, n) -> n).list();
        anota();
    }

    /** Quem bloqueia, desbloqueia ou muda as regras: nenhuma ação começa nem está no meio enquanto isto durar. */
    public void sozinho() {
        banco.sql("select pg_advisory_xact_lock(:qual, 0)").param("qual", BLOQUEIOS).query((r, n) -> n).list();
        anota();
    }

    private static void anota() {
        if (!segura()) {
            TransactionSynchronizationManager.registerSynchronization(new Segurando());
        }
    }

    /** Se esta transação já segura a trava das ações: daqui até o fim dela, ninguém bloqueia nem muda as regras. */
    public static boolean segura() {
        return TransactionSynchronizationManager.isSynchronizationActive()
                && TransactionSynchronizationManager.getSynchronizations().stream().anyMatch(Segurando.class::isInstance);
    }

    public void pessoa(String pessoa) {
        banco.sql("select pg_advisory_xact_lock(:qual, hashtext(:pessoa))").param("qual", PESSOA).param("pessoa", pessoa).query((r, n) -> n).list();
    }

    /** O número, porque o pedido mora na sala-pedidos. */
    public void pedido(long numero) {
        banco.sql("select pg_advisory_xact_lock(:qual, hashint8(:numero))").param("qual", PEDIDO).param("numero", numero).query((r, n) -> n).list();
    }
}
