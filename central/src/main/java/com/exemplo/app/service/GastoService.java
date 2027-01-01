package com.exemplo.app.service;

import com.exemplo.app.model.Conflito;
import com.exemplo.app.model.EntradaInvalida;
import com.exemplo.app.model.GastoDoDia;
import com.exemplo.app.model.Pessoa;
import com.exemplo.app.model.Quem;
import com.exemplo.app.model.Regras;
import com.exemplo.app.model.SomaDoDia;
import com.exemplo.app.model.TetoDoDia;
import com.exemplo.app.model.Uso;
import com.exemplo.app.repository.GastoRepository;
import com.exemplo.app.repository.PessoaRepository;
import com.exemplo.app.repository.TravaRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * O que cada pessoa gasta com o modelo. A entrada reserva o máximo antes de perguntar e troca pelo gasto real depois. Reserva sem acerto
 * continua contando: ninguém sabe se o modelo gastou.
 */
@Service
public class GastoService {

    private static final int POR_PAGINA = 50;
    private static final int PAGINA_MAXIMA = 100_000;
    private static final int DIAS_MAXIMOS = 3660;

    /** {@code mais} diz se há outra página depois desta. */
    public record Pagina(List<GastoDoDia> linhas, boolean mais, SomaDoDia hoje, int teto, ZoneId fuso) {
    }

    /** O gasto de hoje de uma pessoa. */
    public record Hoje(long tokens, int teto, boolean estimado, OffsetDateTime voltaEm) {
    }

    private final TravaRepository travas;
    private final AcessoService acesso;
    private final GastoRepository gastos;
    private final PessoaRepository pessoas;
    private final RegrasService regras;
    private final Clock relogio;

    GastoService(TravaRepository travas, AcessoService acesso, GastoRepository gastos, PessoaRepository pessoas, RegrasService regras, Clock relogio) {
        this.travas = travas;
        this.acesso = acesso;
        this.gastos = gastos;
        this.pessoas = pessoas;
        this.regras = regras;
        this.relogio = relogio;
    }

    /** Se não couber, ou se a pessoa não puder, uma exceção desfaz tudo, e o modelo não é chamado. */
    @Transactional
    public void reserva(Quem quem, UUID id, String modelo, int tokens) {
        // A mesma trava das ações: depois que um bloqueio é confirmado, nenhuma reserva sai.
        travas.acao();
        acesso.exigeAssistente(quem);
        pessoas.lembra(quem);
        Instant agora = relogio.instant();
        Regras valendo = regras.agora();
        LocalDate dia = dia(agora, valendo);
        if (!gastos.somaSeCouber(quem.pessoa(), dia, tokens, valendo.tokensPorPessoaPorDia())) {
            throw new TetoDoDia(fimDo(dia, valendo));
        }
        if (!gastos.reserva(id, quem, dia, modelo, tokens, agora)) {
            throw new Conflito("esta reserva já existe");
        }
    }

    /** Falso quando a reserva nunca existiu. Repetido, não muda nada. */
    @Transactional
    public boolean acerta(UUID id, Uso uso) {
        return gastos.acerta(id, uso, relogio.instant()) || gastos.existe(id);
    }

    @Transactional(readOnly = true)
    public Hoje hoje(Quem quem) {
        Regras valendo = regras.agora();
        LocalDate dia = dia(relogio.instant(), valendo);
        int teto = valendo.tokensPorPessoaPorDia();
        return gastos.doDia(quem.pessoa(), dia).map(g -> new Hoje(g.tokens(), teto, g.estimado(), fimDo(dia, valendo)))
                .orElseGet(() -> new Hoje(0, teto, false, fimDo(dia, valendo)));
    }

    /** {@code dias} conta com hoje. {@code pessoa} nula é todo mundo. */
    @Transactional(readOnly = true)
    public Pagina pagina(int dias, String pessoa, int pagina) {
        if (dias < 1 || dias > DIAS_MAXIMOS) {
            throw new EntradaInvalida("dias vai de 1 a " + DIAS_MAXIMOS);
        }
        if (pagina < 1 || pagina > PAGINA_MAXIMA) {
            throw new EntradaInvalida("pagina vai de 1 a " + PAGINA_MAXIMA);
        }
        Regras valendo = regras.agora();
        LocalDate hoje = dia(relogio.instant(), valendo);
        List<GastoDoDia> linhas = gastos.pagina(hoje.minusDays(dias - 1L), pessoa, (pagina - 1L) * POR_PAGINA, POR_PAGINA + 1);
        boolean mais = linhas.size() > POR_PAGINA;
        return new Pagina(mais ? linhas.subList(0, POR_PAGINA) : linhas, mais, gastos.somaDe(hoje), valendo.tokensPorPessoaPorDia(), valendo.fuso());
    }

    /** Só quem já gastou: a gerência também abre esta tela, e não precisa saber quem mais existe. */
    @Transactional(readOnly = true)
    public List<Pessoa> sugestoes(String comeco) {
        return comeco.isBlank() ? List.of() : pessoas.quemGastouEComecaCom(comeco.strip());
    }

    private static LocalDate dia(Instant agora, Regras valendo) {
        return agora.atZone(valendo.fuso()).toLocalDate();
    }

    private static OffsetDateTime fimDo(LocalDate dia, Regras valendo) {
        return dia.plusDays(1).atStartOfDay(valendo.fuso()).toOffsetDateTime();
    }
}
