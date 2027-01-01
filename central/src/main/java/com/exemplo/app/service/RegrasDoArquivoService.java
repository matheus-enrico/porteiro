package com.exemplo.app.service;

import com.exemplo.app.model.Mudanca;
import com.exemplo.app.model.Regras;
import com.exemplo.app.model.RegrasInvalidas;
import com.exemplo.app.model.VersaoDasRegras;
import com.exemplo.app.repository.RegrasRepository;
import com.exemplo.app.repository.TravaRepository;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Ao iniciar, antes de atender alguém: decide se vale politicas.yaml ou o que está no banco. O arquivo vale na primeira vez, quando o
 * conteúdo dele muda e quando se pede a saída de emergência.
 */
@Service
class RegrasDoArquivoService implements SmartInitializingSingleton {

    private static final Logger LOG = LoggerFactory.getLogger(RegrasDoArquivoService.class);

    private final Regras arquivo;
    private final boolean emergencia;
    private final RegrasRepository versoes;
    private final TravaRepository travas;
    private final PropostaService propostas;
    private final TransactionTemplate transacao;
    private final Clock relogio;

    /** Lê já aqui: arquivo inválido impede de iniciar mesmo com regras boas no banco. */
    RegrasDoArquivoService(@Value("${porteiro.politicas}") Path arquivo, @Value("${porteiro.regras-do-arquivo}") String emergencia,
            RegrasRepository versoes, TravaRepository travas, PropostaService propostas, TransactionTemplate transacao, Clock relogio) {
        this.arquivo = LeitorDeRegras.le(arquivo);
        this.emergencia = "sim".equalsIgnoreCase(emergencia.strip());
        this.versoes = versoes;
        this.travas = travas;
        this.propostas = propostas;
        this.transacao = transacao;
        this.relogio = relogio;
        if (!this.emergencia && !emergencia.isBlank()) {
            LOG.warn("REGRAS_DO_ARQUIVO só aceita \"sim\". O que veio foi ignorado");
        }
    }

    @Override
    public void afterSingletonsInstantiated() {
        transacao.executeWithoutResult(t -> {
            // Também contra outra central iniciando ao mesmo tempo.
            travas.sozinho();
            porQueValeOArquivo().ifPresent(this::passaAValer);
        });
    }

    /** Vazio quando vale o que está no banco. */
    private Optional<String> porQueValeOArquivo() {
        Optional<Long> numero = versoes.numeroAtual();
        if (numero.isEmpty()) {
            return Optional.of("As primeiras regras vieram do arquivo");
        }
        // Compara com a última leitura do arquivo, e não com o que vale: senão, reiniciar desfaria o que foi mudado pela tela.
        String escrito = ConteudoDasRegras.escreve(arquivo);
        if (!versoes.ultimoConteudoDoArquivo().equals(Optional.of(escrito))) {
            return Optional.of("O arquivo de regras mudou");
        }
        String atual = versoes.conteudo(numero.get());
        if (emergencia && !escrito.equals(atual)) {
            return Optional.of("A central foi iniciada com REGRAS_DO_ARQUIVO=sim");
        }
        return lidas(atual).isEmpty() ? Optional.of("As regras guardadas não servem mais para este programa") : Optional.empty();
    }

    private void passaAValer(String motivo) {
        List<Mudanca> mudancas = versoes.numeroAtual().flatMap(n -> lidas(versoes.conteudo(n))).map(antes -> MudancasDasRegras.entre(antes, arquivo))
                .orElse(List.of());
        Instant agora = relogio.instant();
        long numero = versoes.grava(new VersaoDasRegras(0, arquivo.versao(), ConteudoDasRegras.escreve(arquivo), "arquivo", null, null, motivo, mudancas, agora),
                null);
        propostas.mudouPeloArquivo(new RegrasService.Valendo(numero, arquivo), motivo, mudancas);
        LOG.info("{}: vale a versão {} das regras ({})", motivo, numero, arquivo.versao());
    }

    private static Optional<Regras> lidas(String conteudo) {
        try {
            return Optional.of(LeitorDeRegras.le(conteudo));
        } catch (RegrasInvalidas e) {
            LOG.error("As regras guardadas no banco não servem para este programa", e);
            return Optional.empty();
        }
    }
}
