package com.exemplo.app.repository;

import com.exemplo.app.model.Reembolso;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ReembolsoRepository extends JpaRepository<Reembolso, UUID> {

    Optional<Reembolso> findByPessoaAndIdChamada(String pessoa, String idChamada);

    @Query("select coalesce(sum(r.valor), 0) from Reembolso r where r.pedido = :pedido")
    BigDecimal somaDoPedido(long pedido);

    /** Só os diretos: o que outra pessoa aprovou não conta no limite do dia. */
    @Query("select coalesce(sum(r.valor), 0) from Reembolso r where r.pessoa = :pessoa and r.solicitacaoId is null and r.criadoEm >= :desde")
    BigDecimal somaDiretaDesde(String pessoa, Instant desde);
}
