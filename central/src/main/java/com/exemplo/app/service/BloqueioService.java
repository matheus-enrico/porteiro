package com.exemplo.app.service;

import com.exemplo.app.model.Bloqueio;
import com.exemplo.app.model.Chamada;
import com.exemplo.app.model.Conflito;
import com.exemplo.app.model.EntradaInvalida;
import com.exemplo.app.model.Evento;
import com.exemplo.app.model.Quem;
import com.exemplo.app.model.TipoDeBloqueio;
import com.exemplo.app.repository.BloqueioRepository;
import com.exemplo.app.repository.TravaRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Bloquear e desbloquear. Os dois seguram a trava das ações só para si: as que já começaram terminam antes, e as novas esperam e
 * já encontram o bloqueio. Por isso as solicitações canceladas aqui são todas as que havia.
 */
@Service
public class BloqueioService {

    private static final int POR_PAGINA = 50;
    private static final int PAGINA_MAXIMA = 10_000;
    private static final String TELA = "bloqueios";

    /** {@code quantos} são todos os que valem agora, e não só os desta página. */
    public record Pagina(List<Bloqueio> bloqueios, boolean mais, int quantos, Instant agora) {
    }

    /** O que aconteceu, com o id do bloqueio. */
    public record Feito(UUID id, String mensagem) {
    }

    private final TravaRepository travas;
    private final AcessoService acesso;
    private final AlvoService alvos;
    private final BloqueioRepository bloqueios;
    private final CancelamentoService cancelamentos;
    private final HistoricoService historico;
    private final Clock relogio;

    BloqueioService(TravaRepository travas, AcessoService acesso, AlvoService alvos, BloqueioRepository bloqueios, CancelamentoService cancelamentos,
            HistoricoService historico, Clock relogio) {
        this.travas = travas;
        this.acesso = acesso;
        this.alvos = alvos;
        this.bloqueios = bloqueios;
        this.cancelamentos = cancelamentos;
        this.historico = historico;
        this.relogio = relogio;
    }

    @Transactional(readOnly = true)
    public Pagina pagina(int numero) {
        if (numero < 1 || numero > PAGINA_MAXIMA) {
            throw new EntradaInvalida("pagina vai de 1 a " + PAGINA_MAXIMA);
        }
        List<Bloqueio> achados = bloqueios.pagina((numero - 1L) * POR_PAGINA, POR_PAGINA + 1);
        boolean mais = achados.size() > POR_PAGINA;
        return new Pagina(mais ? achados.subList(0, POR_PAGINA) : achados, mais, bloqueios.quantos(), relogio.instant());
    }

    /** O conflito não desfaz a transação: a tentativa de bloquear a si mesmo fica no histórico. */
    @Transactional(noRollbackFor = Conflito.class)
    public Feito bloqueia(Quem quem, String tipo, String alvo, String motivo) {
        // Tudo o que dá para recusar antes da trava é recusado antes: ela faz todas as chamadas esperarem.
        acesso.exigeTela(quem, TELA);
        TipoDeBloqueio qual = AlvoService.tipo(tipo);
        String porque = Entrada.motivoObrigatorio(motivo);
        alvos.nomeDo(qual, alvo);
        travaTudo(quem);
        // De novo: a IA pode ter saído das regras enquanto se esperava.
        String nome = alvos.nomeDo(qual, alvo);

        Chamada chamada = chamada(UUID.randomUUID(), quem, qual, alvo);
        if (qual == TipoDeBloqueio.PESSOA && alvo.equals(quem.pessoa())) {
            historico.registra(chamada.etapa(Evento.NEGADO, "Ninguém bloqueia a si mesmo"));
            throw new Conflito("Você não pode bloquear a si mesmo.");
        }
        Instant agora = relogio.instant();
        if (!bloqueios.grava(chamada.id(), qual, alvo, porque, quem.pessoa(), agora)) {
            throw new Conflito("Este bloqueio já existe: " + nome + " já está bloqueado.");
        }
        historico.registra(chamada.etapa(Evento.BLOQUEADO, qual.titulo() + " " + alvo + ": " + porque));
        return new Feito(chamada.id(), "Bloqueio de " + nome + " feito. " + cancelamentos.cancela(quem, qual, alvo, agora));
    }

    /** Vazio quando o bloqueio não existe. */
    @Transactional
    public Optional<Feito> desbloqueia(Quem quem, UUID id, String motivo) {
        acesso.exigeTela(quem, TELA);
        String porque = Entrada.motivoObrigatorio(motivo);
        travaTudo(quem);
        return bloqueios.alvoDe(id).map(b -> {
            if (!bloqueios.solta(id, porque, quem.pessoa(), relogio.instant())) {
                throw new Conflito("Este bloqueio já não vale: alguém desbloqueou antes.");
            }
            TipoDeBloqueio tipo = AlvoService.tipo(b.tipo());
            historico.registra(chamada(id, quem, tipo, b.alvo()).etapa(Evento.DESBLOQUEADO, tipo.titulo() + " " + b.alvo() + ": " + porque));
            return new Feito(id, "Desbloqueio feito. O que foi cancelado continua cancelado.");
        });
    }

    private void travaTudo(Quem quem) {
        travas.sozinho();
        // Só com a trava: enquanto esperava, quem está bloqueando pode ter sido bloqueado, ou a equipe pode ter perdido a tela.
        acesso.exigePessoaLivre(quem);
        acesso.exigeTela(quem, TELA);
        historico.lembra(quem);
    }

    /** Bloqueio e desbloqueio têm o mesmo id no histórico: um leva ao outro. */
    private static Chamada chamada(UUID id, Quem quem, TipoDeBloqueio tipo, String alvo) {
        return new Chamada(id, quem, null, Map.of("tipo", tipo.nome(), "alvo", alvo));
    }
}
