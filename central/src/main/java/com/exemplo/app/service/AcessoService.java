package com.exemplo.app.service;

import com.exemplo.app.model.Quem;
import com.exemplo.app.model.Regras;
import com.exemplo.app.model.SemPermissao;
import com.exemplo.app.repository.BloqueioRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** Quem está bloqueado e quem abre cada tela. Lê do banco a cada chamada: guardado na memória, um bloqueio demoraria a valer. */
@Service
public class AcessoService {

    private final BloqueioRepository bloqueios;
    private final Regras regras;

    AcessoService(BloqueioRepository bloqueios, Regras regras) {
        this.bloqueios = bloqueios;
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
        if (!bloqueios.ativos(quem.pessoa(), null, null).isEmpty()) {
            throw new SemPermissao("Você está bloqueado pela segurança.", true);
        }
    }

    public void exigeTela(Quem quem, String tela) {
        if (!regras.telasDe(quem).contains(tela)) {
            throw new SemPermissao("Sua equipe não tem permissão para esta tela.", false);
        }
    }
}
