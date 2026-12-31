package com.exemplo.app.service;

import com.exemplo.app.model.EntradaInvalida;
import com.exemplo.app.model.Etapa;
import com.exemplo.app.model.Linha;
import com.exemplo.app.model.Pessoa;
import com.exemplo.app.model.Quem;
import com.exemplo.app.model.Regras;
import com.exemplo.app.repository.HistoricoRepository;
import com.exemplo.app.repository.HistoricoRepository.Busca;
import com.exemplo.app.repository.PessoaRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class HistoricoService {

    public static final int POR_PAGINA = 50;
    /** As ações das pessoas no painel usam este nome, que não é de nenhuma IA. */
    private static final String PAINEL = "painel";
    private static final Duration ESPERA_DO_RESULTADO = Duration.ofMinutes(1);

    /** Uma página. {@code maisNovas} e {@code maisAntigas} dizem se há outra para cada lado. */
    public record Pagina(List<Linha> linhas, boolean maisNovas, boolean maisAntigas) {
    }

    private final HistoricoRepository historico;
    private final PessoaRepository pessoas;
    private final RegrasService regras;
    private final Clock relogio;

    HistoricoService(HistoricoRepository historico, PessoaRepository pessoas, RegrasService regras, Clock relogio) {
        this.historico = historico;
        this.pessoas = pessoas;
        this.regras = regras;
        this.relogio = relogio;
    }

    /** Sempre dentro da transação da ação: se a linha não puder ser gravada, a ação também não acontece. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void registra(Etapa etapa) {
        historico.grava(etapa, relogio.instant(), regras.agora().versao(), 1);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void registraRecusa(Etapa etapa, Instant quando, int quantidade) {
        historico.grava(etapa, quando, regras.agora().versao(), quantidade);
    }

    /** A ação já foi desfeita: aqui só fica o rastro, com a hora em que ela falhou. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void registraFalha(Etapa etapa, Instant quando) {
        historico.grava(etapa, quando, regras.agora().versao(), 1);
    }

    /** Guarda o nome de quem apareceu, para as telas não mostrarem só o login. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lembra(Quem quem) {
        pessoas.lembra(quem);
    }

    @Transactional(readOnly = true)
    public boolean terminouConcluida(UUID chamadaId) {
        return historico.terminouConcluida(chamadaId);
    }

    @Transactional(readOnly = true)
    public Pagina pagina(int dias, Map<String, String> filtros, Long antes, Long depois) {
        if (antes != null && depois != null) {
            throw new EntradaInvalida("use antes ou depois, e não os dois");
        }
        Instant desde = relogio.instant().minus(Duration.ofDays(dias));
        List<Linha> linhas = historico.busca(new Busca(desde, filtros, antes, depois, POR_PAGINA + 1), limite());
        boolean sobrou = linhas.size() > POR_PAGINA;
        if (depois != null) {
            return new Pagina(sobrou ? linhas.subList(1, linhas.size()) : linhas, sobrou, true);
        }
        return new Pagina(sobrou ? linhas.subList(0, POR_PAGINA) : linhas, antes != null, sobrou);
    }

    /** As opções do filtro: as das regras de agora e as que já apareceram, porque as linhas de uma IA que saiu continuam aqui. */
    @Transactional(readOnly = true)
    public List<String> ias(Regras agora) {
        return Stream.concat(agora.ias().stream(), historico.ias().stream().filter(ia -> !PAINEL.equals(ia))).distinct().sorted().toList();
    }

    @Transactional(readOnly = true)
    public List<Linha> caminho(long id) {
        return historico.caminho(id, limite());
    }

    @Transactional(readOnly = true)
    public List<Pessoa> sugestoes(String comeco) {
        return comeco.isBlank() ? List.of() : pessoas.comecaCom(comeco.strip());
    }

    /** "Permitido" de antes disto já devia ter um resultado. */
    private Instant limite() {
        return relogio.instant().minus(ESPERA_DO_RESULTADO);
    }
}
