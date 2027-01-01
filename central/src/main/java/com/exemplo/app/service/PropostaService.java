package com.exemplo.app.service;

import com.exemplo.app.model.Conflito;
import com.exemplo.app.model.EntradaInvalida;
import com.exemplo.app.model.Etapa;
import com.exemplo.app.model.Evento;
import com.exemplo.app.model.MotivoDaRecusa;
import com.exemplo.app.model.Mudanca;
import com.exemplo.app.model.Proposta;
import com.exemplo.app.model.Quem;
import com.exemplo.app.model.Regras;
import com.exemplo.app.model.RegrasInvalidas;
import com.exemplo.app.model.SemPermissao;
import com.exemplo.app.model.VersaoDasRegras;
import com.exemplo.app.repository.PropostaRepository;
import com.exemplo.app.repository.RegrasRepository;
import com.exemplo.app.repository.TravaRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Mudar as regras pede duas pessoas: uma propõe, outra aprova. Aprovar segura a trava das ações só para si, como quem bloqueia: as que já
 * começaram terminam antes, e as novas esperam e já encontram a regra nova. Conflito e falta de permissão não desfazem a transação: a
 * tentativa fica no histórico.
 */
@Service
@Transactional(noRollbackFor = {Conflito.class, SemPermissao.class})
public class PropostaService {

    static final String TELA = "regras";
    /** Os campos que uma proposta tem de trazer iguais aos atuais. */
    public static final List<String> SO_PELO_ARQUIVO = List.of("fuso", "telas.regras", "aprovadores_das_regras");
    private static final String MOTIVO = "motivo";
    private static final String JA_RESOLVIDA = "ja_resolvida";
    private static final String REGRAS_MUDARAM = "regras_mudaram";
    private static final int CAMPO_MAXIMO = 200;

    /** Como a proposta ficou, com a frase para a pessoa. */
    public record Feita(UUID id, String situacao, String mensagem, List<Mudanca> mudancas) {
    }

    private final TravaRepository travas;
    private final AcessoService acesso;
    private final RegrasService regras;
    private final RegrasRepository versoes;
    private final PropostaRepository propostas;
    private final HistoricoService historico;
    private final Clock relogio;

    PropostaService(TravaRepository travas, AcessoService acesso, RegrasService regras, RegrasRepository versoes, PropostaRepository propostas,
            HistoricoService historico, Clock relogio) {
        this.travas = travas;
        this.acesso = acesso;
        this.regras = regras;
        this.versoes = versoes;
        this.propostas = propostas;
        this.historico = historico;
        this.relogio = relogio;
    }

    /** {@code escritas} é o conteúdo inteiro das regras, em JSON, com os nomes do arquivo. */
    public Feita propoe(Quem quem, Long partida, String escritas, String motivo) {
        acesso.exigeTela(quem, TELA);
        String porque = motivo(motivo);
        if (partida == null) {
            throw new RegrasInvalidas("", "partida", "falta este campo");
        }
        // Junto com as ações: só quem bloqueia ou aprova espera por isto. Duas propostas ao mesmo tempo, o banco separa.
        travas.acao();
        acesso.exigePessoaLivre(quem);
        acesso.exigeTela(quem, TELA);
        historico.lembra(quem);
        RegrasService.Valendo valendo = regras.valendo();
        if (valendo.numero() != partida) {
            throw mudaram();
        }
        propostas.aberta().ifPresent(p -> {
            throw jaHa(p);
        });
        Regras novas = conferidas(escritas, valendo.regras());
        List<Mudanca> mudancas = MudancasDasRegras.entre(valendo.regras(), novas);
        if (mudancas.isEmpty()) {
            throw new RegrasInvalidas("", TELA, "a proposta não muda nada");
        }
        Proposta nova = new Proposta(UUID.randomUUID(), partida, ConteudoDasRegras.escreve(novas), mudancas, porque, quem.pessoa(), quem.nome(),
                quem.equipe().orElseThrow(), Proposta.AGUARDANDO, relogio.instant());
        if (!propostas.grava(nova)) {
            throw propostas.aberta().map(PropostaService::jaHa).orElseGet(() -> new Conflito("Outra pessoa propôs neste instante. Olhe as regras de novo."));
        }
        registra(nova, quem, Evento.REGRAS_PROPOSTAS, porque);
        return new Feita(nova.id(), nova.situacao(), "Proposta feita. Outra pessoa precisa aprovar, e até lá valem as regras de antes.", mudancas);
    }

    /** Vazio quando a proposta não existe. */
    public Optional<Feita> aprova(Quem quem, UUID id) {
        acesso.exigeTela(quem, TELA);
        if (!propostas.existe(id)) {
            return Optional.empty();
        }
        travas.sozinho();
        Proposta p = aberta(quem, id, true);
        RegrasService.Valendo valendo = regras.valendo();
        if (acesso.bloqueioDe(p.pessoa())) {
            cancela(p, quem, "Quem propôs está com bloqueio da segurança");
            throw resolvida(Proposta.CANCELADA);
        }
        if (valendo.numero() != p.partida()) {
            cancela(p, quem, "As regras mudaram depois que ela foi feita");
            throw mudaram();
        }
        Regras novas = conferidas(p.conteudo(), valendo.regras());
        Instant agora = relogio.instant();
        long numero = versoes.grava(new VersaoDasRegras(0, novas.versao(), p.conteudo(), "tela", p.pessoa(), quem.pessoa(), p.motivo(), p.mudancas(), agora),
                p.id());
        propostas.resolve(id, Proposta.APROVADA, quem.pessoa(), null, agora);
        // A linha guarda a versão que ela fez valer. A de antes está na linha da proposta.
        regras.passaAValer(new RegrasService.Valendo(numero, novas));
        registra(p, quem, Evento.REGRAS_MUDADAS, "Propostas por " + p.pessoa() + ": " + p.motivo());
        return Optional.of(new Feita(id, Proposta.APROVADA, "As regras novas estão valendo.", p.mudancas()));
    }

    public Optional<Feita> nega(Quem quem, UUID id, String motivo) {
        acesso.exigeTela(quem, TELA);
        if (!propostas.existe(id)) {
            return Optional.empty();
        }
        String escrito = Entrada.motivoDeQuemNega(motivo);
        travas.acao();
        Proposta p = aberta(quem, id, true);
        propostas.resolve(id, Proposta.NEGADA, quem.pessoa(), escrito, relogio.instant());
        registra(p, quem, Evento.REGRAS_NEGADAS, escrito == null ? "Negadas no painel" : "Negadas no painel: " + escrito);
        return Optional.of(new Feita(id, Proposta.NEGADA, "Proposta negada. Nada mudou.", p.mudancas()));
    }

    /** Só a própria: a dos outros se nega. */
    public Optional<Feita> retira(Quem quem, UUID id) {
        acesso.exigeTela(quem, TELA);
        if (!propostas.existe(id)) {
            return Optional.empty();
        }
        travas.acao();
        Proposta p = aberta(quem, id, false);
        cancela(p, quem, "Retirada por quem propôs");
        return Optional.of(new Feita(id, Proposta.CANCELADA, "Proposta retirada. Nada mudou.", p.mudancas()));
    }

    /** O bloqueio de quem propôs. Na transação dele, que segura a trava sozinha. */
    @Transactional(propagation = Propagation.MANDATORY)
    boolean cancelaDaPessoa(Quem quem, String pessoa) {
        Optional<Proposta> dela = propostas.aberta().filter(p -> p.pessoa().equals(pessoa));
        dela.ifPresent(p -> cancela(p, quem, "Cancelada pelo bloqueio da pessoa " + pessoa));
        return dela.isPresent();
    }

    /** A versão que veio do arquivo já está gravada. {@code quem} não existe: foi quem mexe no servidor. */
    @Transactional(propagation = Propagation.MANDATORY)
    void mudouPeloArquivo(RegrasService.Valendo nova, String motivo, List<Mudanca> mudancas) {
        regras.passaAValer(nova);
        propostas.aberta().ifPresent(p -> cancela(p, null, "O arquivo de regras passou na frente"));
        historico.registra(new Etapa(UUID.randomUUID(), null, null, null, null, Map.of(), Evento.REGRAS_MUDADAS, "Pelo arquivo: " + motivo, mudancas));
    }

    /** Com a trava, confere quem é e se a proposta ainda aguarda. */
    private Proposta aberta(Quem quem, UUID id, boolean deOutra) {
        acesso.exigePessoaLivre(quem);
        acesso.exigeTela(quem, TELA);
        historico.lembra(quem);
        Proposta p = propostas.trava(id).orElseThrow();
        Optional<String> recusa = deOutra ? recusaDeQuemResolve(quem, p)
                : Optional.of("Só quem propôs pode retirar a proposta.").filter(r -> !p.pessoa().equals(quem.pessoa()));
        if (recusa.isPresent()) {
            registra(new Etapa(UUID.randomUUID(), null, null, quem, null, parametros(p), Evento.NEGADO, recusa.get(), List.of()));
            throw new SemPermissao(recusa.get(), MotivoDaRecusa.SEM_PERMISSAO);
        }
        if (!Proposta.AGUARDANDO.equals(p.situacao())) {
            throw resolvida(p.situacao());
        }
        return p;
    }

    private Optional<String> recusaDeQuemResolve(Quem quem, Proposta p) {
        if (p.pessoa().equals(quem.pessoa())) {
            return Optional.of("Ninguém aprova nem nega a própria proposta.");
        }
        return acesso.aprovaRegras(quem) ? Optional.empty() : Optional.of("Sua equipe não aprova mudanças das regras.");
    }

    /** As mesmas exigências do arquivo, e três campos que só mudam por ele: assim ninguém se dá poder sobre as regras. */
    private static Regras conferidas(String escritas, Regras atuais) {
        Regras novas;
        try {
            novas = LeitorDeRegras.le(escritas);
        } catch (RegrasInvalidas e) {
            // O nome do campo também vem de fora.
            throw new RegrasInvalidas("", Texto.curto(e.campo(), CAMPO_MAXIMO), e.problema(), e);
        }
        soPeloArquivo(0, atuais.fuso(), novas.fuso());
        soPeloArquivo(1, atuais.telas().get(TELA), novas.telas().get(TELA));
        soPeloArquivo(2, atuais.aprovadoresDasRegras(), novas.aprovadoresDasRegras());
        return novas;
    }

    private static void soPeloArquivo(int qual, Object atual, Object novo) {
        if (!atual.equals(novo)) {
            throw new RegrasInvalidas("", SO_PELO_ARQUIVO.get(qual), "só muda pelo arquivo de regras");
        }
    }

    private static String motivo(String motivo) {
        try {
            return Entrada.motivoObrigatorio(motivo);
        } catch (EntradaInvalida e) {
            throw new RegrasInvalidas("", MOTIVO, e.getMessage(), e);
        }
    }

    private void cancela(Proposta p, Quem quem, String porque) {
        propostas.resolve(p.id(), Proposta.CANCELADA, quem == null ? null : quem.pessoa(), porque, relogio.instant());
        registra(p, quem, Evento.REGRAS_CANCELADAS, porque);
    }

    /** Todas as linhas de uma proposta têm o mesmo id de chamada: uma leva às outras. */
    private void registra(Proposta p, Quem quem, Evento evento, String motivo) {
        registra(new Etapa(p.id(), null, null, quem, null, parametros(p), evento, motivo, p.mudancas()));
    }

    private void registra(Etapa etapa) {
        historico.registra(etapa);
    }

    private static Map<String, String> parametros(Proposta p) {
        Map<String, String> parametros = new LinkedHashMap<>();
        parametros.put("proposta", p.id().toString());
        parametros.put("proposta_por", p.pessoa());
        parametros.put("motivo_da_proposta", p.motivo());
        return parametros;
    }

    private static Conflito mudaram() {
        return new Conflito("As regras mudaram depois que você abriu a tela. Olhe as novas e proponha de novo.", Map.of(MOTIVO, REGRAS_MUDARAM));
    }

    private static Conflito jaHa(Proposta p) {
        return new Conflito("Já há uma proposta de " + p.nome() + " esperando aprovação. É preciso esperar que ela seja resolvida.",
                Map.of(MOTIVO, "ja_ha_proposta", "autor", p.nome()));
    }

    private static Conflito resolvida(String situacao) {
        return new Conflito("Esta proposta já foi " + situacao + ".", Map.of(MOTIVO, JA_RESOLVIDA, "situacao", situacao));
    }
}
