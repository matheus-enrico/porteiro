package com.exemplo.app.repository;

import com.exemplo.app.model.Solicitacao;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface SolicitacaoRepository extends JpaRepository<Solicitacao, UUID> {

    Optional<Solicitacao> findByPessoaAndIdChamada(String pessoa, String idChamada);

    @Query("select coalesce(sum(s.valor), 0) from Solicitacao s where s.pedido = :pedido and s.situacao = 'aguardando' and s.venceEm > :agora")
    BigDecimal somaAbertaDoPedido(long pedido, Instant agora);
}
