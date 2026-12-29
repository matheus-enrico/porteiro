package com.exemplo.app.service;

import com.exemplo.app.model.EntradaInvalida;
import com.exemplo.app.model.Ferramenta;
import com.exemplo.app.model.Pessoa;
import com.exemplo.app.model.Regras;
import com.exemplo.app.model.TipoDeBloqueio;
import com.exemplo.app.repository.PessoaRepository;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Quem e o que existe para bloquear. Um nome errado bloquearia ninguém, e quem bloqueou acharia que está seguro. */
@Service
public class AlvoService {

    private static final int SUGESTOES = 5;
    private static final int TAMANHO_MAXIMO = 100;

    private final PessoaRepository pessoas;
    private final Regras regras;

    AlvoService(PessoaRepository pessoas, Regras regras) {
        this.pessoas = pessoas;
        this.regras = regras;
    }

    static TipoDeBloqueio tipo(String nome) {
        return TipoDeBloqueio.de(nome).orElseThrow(() -> new EntradaInvalida("o tipo é pessoa, ia ou ferramenta"));
    }

    /** Até 5 que combinam com o que a pessoa escreveu. A equipe só existe para pessoas. */
    @Transactional(readOnly = true)
    public List<Pessoa> sugestoes(String tipo, String escrito) {
        TipoDeBloqueio qual = tipo(tipo);
        String texto = semZero(escrito).strip();
        if (texto.isEmpty()) {
            return List.of();
        }
        return switch (qual) {
            case PESSOA -> pessoas.comecaCom(texto);
            case IA -> queTem(regras.ias().stream(), texto);
            case FERRAMENTA -> queTem(Stream.of(Ferramenta.values()).map(Ferramenta::nome), texto);
        };
    }

    /** "Claude Code" acha claude-code, e "ver solicitacao" acha ver_solicitacao. */
    private static List<Pessoa> queTem(Stream<String> nomes, String texto) {
        String simples = soLetras(texto);
        return nomes.filter(n -> soLetras(n).contains(simples)).limit(SUGESTOES).map(n -> new Pessoa(n, n, null)).toList();
    }

    private static String soLetras(String nome) {
        return nome.toLowerCase(Locale.ROOT).replaceAll("[ _-]+", " ");
    }

    /** O nome para mostrar, ou a recusa de um alvo que não existe. */
    @Transactional(propagation = Propagation.MANDATORY)
    String nomeDo(TipoDeBloqueio tipo, String alvo) {
        if (alvo == null || alvo.isBlank()) {
            throw new EntradaInvalida("escolha quem ou o que bloquear");
        }
        semZero(alvo);
        return switch (tipo) {
            case PESSOA -> pessoas.nomeDe(alvo).orElseThrow(() -> new EntradaInvalida("ninguém com o login " + Texto.limpo(alvo) + " usou o Porteiro ainda"));
            case IA -> exige(regras.ias().contains(alvo), alvo, "a IA " + Texto.limpo(alvo) + " não está nas regras");
            case FERRAMENTA -> exige(Ferramenta.de(alvo).isPresent(), alvo, "a ferramenta " + Texto.limpo(alvo) + " não existe");
        };
    }

    private static String exige(boolean existe, String alvo, String recusa) {
        if (!existe) {
            throw new EntradaInvalida(recusa);
        }
        return alvo;
    }

    /** O PostgreSQL não aceita o caractere zero em texto: sem isto, ele viraria erro do servidor. */
    private static String semZero(String texto) {
        if (texto.length() > TAMANHO_MAXIMO || texto.indexOf('\0') >= 0) {
            throw new EntradaInvalida("o nome não está no formato certo");
        }
        return texto;
    }
}
