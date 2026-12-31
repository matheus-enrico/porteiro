package com.exemplo.app.service;

import com.exemplo.app.model.Ferramenta;
import com.exemplo.app.model.Quem;
import com.exemplo.app.model.Regras;
import com.exemplo.app.model.SemPermissao;
import com.exemplo.app.repository.BloqueioRepository;
import com.exemplo.app.repository.PessoaRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Quem está bloqueado e quem abre cada tela. Lê do banco a cada chamada: guardado na memória, um bloqueio demoraria a valer. */
@Service
public class AcessoService {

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
        List<String> tipos = bloqueios.ativos(quem.pessoa(), quem.ia(), ferramenta).stream().map(BloqueioRepository.Ativo::tipo).toList();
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
            throw new SemPermissao("Você está bloqueado pela segurança.", true);
        }
    }

    /** As telas de quem chegou ao painel. Guarda quem é: sem isso, quem só olha não apareceria para ser bloqueado. */
    @Transactional
    public List<String> chegou(Quem quem) {
        pessoas.lembra(quem);
        return regras.telasDe(quem);
    }

    public void exigeTela(Quem quem, String tela) {
        if (!regras.telasDe(quem).contains(tela)) {
            throw new SemPermissao("Sua equipe não tem permissão para esta tela.", false);
        }
    }
}
