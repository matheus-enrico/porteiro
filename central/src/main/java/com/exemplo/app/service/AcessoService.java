package com.exemplo.app.service;

import com.exemplo.app.model.Ferramenta;
import com.exemplo.app.model.MotivoDaRecusa;
import com.exemplo.app.model.Quem;
import com.exemplo.app.model.Regras;
import com.exemplo.app.model.SemPermissao;
import com.exemplo.app.repository.BloqueioRepository;
import com.exemplo.app.repository.PessoaRepository;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Quem está bloqueado e quem abre cada tela. Lê do banco a cada chamada: guardado na memória, um bloqueio demoraria a valer. */
@Service
public class AcessoService {

    private static final String ASSISTENTE = "assistente";

    private final BloqueioRepository bloqueios;
    private final PessoaRepository pessoas;
    private final Regras regras;

    AcessoService(BloqueioRepository bloqueios, PessoaRepository pessoas, Regras regras) {
        this.bloqueios = bloqueios;
        this.pessoas = pessoas;
        this.regras = regras;
    }

    /** A frase para quem foi bloqueado, ou por causa de quê. Vazio quer dizer que nada impede. */
    public Optional<String> bloqueio(Quem quem, String ferramenta) {
        return bloqueio(quem, ferramenta, "você está bloqueado pela segurança");
    }

    /** O mesmo, para contar a outra pessoa. */
    public Optional<String> bloqueioDeQuemPediu(Quem quem, String ferramenta) {
        return bloqueio(quem, ferramenta, "a pessoa " + quem.pessoa() + " está com bloqueio da segurança");
    }

    /** O que a pessoa pode usar agora, com esta IA. */
    List<String> liberadas(Quem quem) {
        List<String> daEquipe = Stream.of(Ferramenta.values()).filter(f -> regras.recusa(quem, f).isEmpty()).map(Ferramenta::nome).toList();
        if (daEquipe.isEmpty()) {
            return daEquipe;
        }
        List<BloqueioRepository.Ativo> ativos = bloqueios.ativosEntre(quem.pessoa(), quem.ia(), daEquipe);
        if (ativos.stream().anyMatch(a -> !"ferramenta".equals(a.tipo()))) {
            return List.of();
        }
        List<String> bloqueadas = ativos.stream().map(BloqueioRepository.Ativo::alvo).toList();
        return daEquipe.stream().filter(f -> !bloqueadas.contains(f)).toList();
    }

    /** O que impede agora a chamada que já tinha sido aceita. */
    Optional<String> impedeQuemPediu(Quem quem, Ferramenta ferramenta) {
        return bloqueioDeQuemPediu(quem, ferramenta.nome()).or(() -> regras.recusa(quem, ferramenta));
    }

    /** Sem regra para a equipe, quem recusa é {@link #impedeQuemPediu}, com o motivo certo. */
    boolean aprovaOsDaEquipe(Quem quem, String equipe) {
        return regras.reembolsoDe(equipe).map(r -> quem.equipe().equals(Optional.of(r.aprovadores()))).orElse(true);
    }

    /** Só a pessoa, seja qual for a IA ou a ferramenta: quem resolve no painel não usa nenhuma. */
    Optional<String> bloqueioDaPessoa(Quem quem) {
        return bloqueios.ativos(quem.pessoa(), null, null).isEmpty() ? Optional.empty()
                : Optional.of("a pessoa " + quem.pessoa() + " está com bloqueio da segurança");
    }

    private Optional<String> bloqueio(Quem quem, String ferramenta, String daPessoa) {
        List<String> tipos = tiposBloqueados(quem, ferramenta);
        if (tipos.contains("pessoa")) {
            return Optional.of(daPessoa);
        }
        if (tipos.contains("ia")) {
            return Optional.of("a IA " + quem.ia() + " está bloqueada pela segurança");
        }
        return tipos.isEmpty() ? Optional.empty() : Optional.of("a ferramenta " + ferramenta + " está bloqueada pela segurança");
    }

    public void exigePessoaLivre(Quem quem) {
        if (bloqueioDaPessoa(quem).isPresent()) {
            throw bloqueada();
        }
    }

    private static SemPermissao bloqueada() {
        return new SemPermissao("Você está bloqueado pela segurança.", MotivoDaRecusa.PESSOA_BLOQUEADA);
    }

    /** Quem pode usar o modelo: só o assistente, em nome de quem tem com ele alguma ação que não esteja bloqueada. */
    void exigeAssistente(Quem quem) {
        List<String> tipos = tiposBloqueados(quem, null);
        if (tipos.contains("pessoa")) {
            throw bloqueada();
        }
        if (tipos.contains("ia")) {
            throw new SemPermissao("A IA " + quem.ia() + " está bloqueada pela segurança.", MotivoDaRecusa.IA_BLOQUEADA);
        }
        exigeAlgumaAcao(quem);
    }

    private void exigeAlgumaAcao(Quem quem) {
        List<Ferramenta> liberadas = Stream.of(Ferramenta.values()).filter(f -> regras.recusa(quem, f).isEmpty()).toList();
        if (!ASSISTENTE.equals(quem.ia()) || liberadas.isEmpty()) {
            throw new SemPermissao("Sua equipe não pode usar o assistente.", MotivoDaRecusa.SEM_PERMISSAO);
        }
        if (liberadas.stream().allMatch(f -> !tiposBloqueados(quem, f.nome()).isEmpty())) {
            throw new SemPermissao("O que você pode fazer pelo assistente está bloqueado pela segurança.", MotivoDaRecusa.FERRAMENTA_BLOQUEADA);
        }
    }

    private List<String> tiposBloqueados(Quem quem, String ferramenta) {
        return bloqueios.ativos(quem.pessoa(), quem.ia(), ferramenta).stream().map(BloqueioRepository.Ativo::tipo).toList();
    }

    /** As telas de quem chegou ao painel. Guarda quem é: sem isso, quem só olha não apareceria para ser bloqueado. */
    @Transactional
    public List<String> chegou(Quem quem) {
        pessoas.lembra(quem);
        return regras.telasDe(quem);
    }

    public void exigeTela(Quem quem, String tela) {
        if (!regras.telasDe(quem).contains(tela)) {
            throw new SemPermissao("Sua equipe não tem permissão para esta tela.", MotivoDaRecusa.SEM_PERMISSAO);
        }
    }
}
