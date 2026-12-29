package com.exemplo.app.repository;

import com.exemplo.app.model.Solicitacao;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;

public interface SolicitacaoRepository extends JpaRepository<Solicitacao, UUID> {

    /** O que travar antes de olhar a solicitação. Nenhum dos dois muda depois de criada. */
    interface Donos {
        String getPessoa();

        long getPedido();
    }

    Optional<Solicitacao> findByPessoaAndIdChamada(String pessoa, String idChamada);

    @Query("select coalesce(sum(s.valor), 0) from Solicitacao s where s.pedido = :pedido and s.situacao = 'aguardando' and s.venceEm > :agora")
    BigDecimal somaAbertaDoPedido(long pedido, Instant agora);

    @Query("select s.pessoa as pessoa, s.pedido as pedido from Solicitacao s where s.id = :id")
    Optional<Donos> donos(UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Solicitacao s where s.id = :id")
    Optional<Solicitacao> trava(UUID id);

    /** As abertas que um bloqueio atinge. Só para quem segura a trava das ações sozinho: ninguém mais mexe nelas. */
    @Query("select s from Solicitacao s where s.situacao = 'aguardando' and s.venceEm > :agora order by s.venceEm")
    List<Solicitacao> abertas(Instant agora);

    @Query("select s from Solicitacao s where s.situacao = 'aguardando' and s.venceEm > :agora and s.pessoa = :pessoa order by s.venceEm")
    List<Solicitacao> abertasDaPessoa(String pessoa, Instant agora);

    @Query("select s from Solicitacao s where s.situacao = 'aguardando' and s.venceEm > :agora and s.ia = :ia order by s.venceEm")
    List<Solicitacao> abertasDaIa(String ia, Instant agora);

    /** As que passaram do prazo e ninguém marcou. Pula (-2) as que outra cópia da central, ou alguém aprovando, já segura. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
    @Query("select s from Solicitacao s where s.situacao = 'aguardando' and s.venceEm <= :agora order by s.venceEm limit 500")
    List<Solicitacao> travaVencidas(Instant agora);
}
