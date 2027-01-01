package com.exemplo.app.service;

import com.exemplo.app.model.EntradaInvalida;
import com.exemplo.app.model.Proposta;
import com.exemplo.app.model.Quem;
import com.exemplo.app.model.Regras;
import com.exemplo.app.model.VersaoDasRegras;
import com.exemplo.app.repository.PropostaRepository;
import com.exemplo.app.repository.RegrasRepository;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** O que a tela de regras lê. */
@Service
@Transactional(readOnly = true)
public class TelaDeRegrasService {

    private static final int POR_PAGINA = 20;
    private static final int PAGINA_MAXIMA = 10_000;

    /** O que quem pergunta pode fazer agora. {@code resolver} é aprovar ou negar a proposta aberta. */
    public record Pode(boolean propor, boolean resolver, boolean retirar) {
    }

    public record Agora(VersaoDasRegras versao, Optional<Proposta> aberta, Pode pode, ZoneId fuso) {
    }

    public record Pagina(List<VersaoDasRegras> versoes, boolean mais, ZoneId fuso) {
    }

    private final RegrasService regras;
    private final RegrasRepository versoes;
    private final PropostaRepository propostas;

    TelaDeRegrasService(RegrasService regras, RegrasRepository versoes, PropostaRepository propostas) {
        this.regras = regras;
        this.versoes = versoes;
        this.propostas = propostas;
    }

    public Agora agora(Quem quem) {
        // Uma leitura só: a permissão, o conteúdo e o que a pessoa pode são sempre da mesma versão.
        RegrasService.Valendo valendo = regras.valendo();
        AcessoService.exigeTela(quem, PropostaService.TELA, valendo.regras());
        Optional<Proposta> aberta = propostas.aberta();
        boolean minha = aberta.filter(p -> p.pessoa().equals(quem.pessoa())).isPresent();
        Pode pode = new Pode(aberta.isEmpty(), aberta.isPresent() && !minha && AcessoService.aprovaRegras(quem, valendo.regras()), minha);
        return new Agora(versoes.versao(valendo.numero()), aberta, pode, valendo.regras().fuso());
    }

    public Pagina pagina(Quem quem, int numero) {
        Regras valendo = regras.agora();
        AcessoService.exigeTela(quem, PropostaService.TELA, valendo);
        if (numero < 1 || numero > PAGINA_MAXIMA) {
            throw new EntradaInvalida("pagina vai de 1 a " + PAGINA_MAXIMA);
        }
        List<VersaoDasRegras> achadas = versoes.pagina((numero - 1L) * POR_PAGINA, POR_PAGINA + 1);
        boolean mais = achadas.size() > POR_PAGINA;
        return new Pagina(mais ? achadas.subList(0, POR_PAGINA) : achadas, mais, valendo.fuso());
    }
}
