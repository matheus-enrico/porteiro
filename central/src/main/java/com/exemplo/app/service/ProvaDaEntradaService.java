package com.exemplo.app.service;

import com.exemplo.app.client.ChavesDaEntrada;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.io.IOException;
import java.text.ParseException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Confere a prova de quem chama: um JWT ES256 curto. Só serve a da entrada, feita para a central. */
@Service
public class ProvaDaEntradaService {

    private static final Logger LOG = LoggerFactory.getLogger(ProvaDaEntradaService.class);
    private static final String DE = "entrada";
    private static final List<String> PARA = List.of("central");
    private static final Duration VALIDADE = Duration.ofSeconds(30);
    private static final Duration JANELA = Duration.ofSeconds(30);
    private static final int BUSCAS_POR_JANELA = 2;

    private final ChavesDaEntrada entrada;
    private final Clock relogio;
    private final Deque<Instant> buscas = new ArrayDeque<>();
    private volatile JWKSet guardadas = new JWKSet();

    ProvaDaEntradaService(ChavesDaEntrada entrada, Clock relogio) {
        this.entrada = entrada;
        this.relogio = relogio;
    }

    public boolean serve(String prova) {
        if (prova == null) {
            return false;
        }
        try {
            SignedJWT lida = SignedJWT.parse(prova);
            // Nada do que está escrito nela vale antes de a assinatura ser conferida.
            return assinadaPelaEntrada(lida) && dadosCertos(lida.getJWTClaimsSet());
        } catch (ParseException | JOSEException e) {
            LOG.debug("Prova fora do formato", e);
            return false;
        }
    }

    private boolean assinadaPelaEntrada(SignedJWT prova) throws JOSEException {
        String nome = prova.getHeader().getKeyID();
        if (nome == null || !JWSAlgorithm.ES256.equals(prova.getHeader().getAlgorithm())) {
            return false;
        }
        return chave(nome) instanceof ECKey chave && prova.verify(new ECDSAVerifier(chave));
    }

    private boolean dadosCertos(JWTClaimsSet dados) {
        if (!DE.equals(dados.getIssuer()) || !PARA.equals(dados.getAudience()) || dados.getExpirationTime() == null) {
            return false;
        }
        Duration falta = Duration.between(relogio.instant(), dados.getExpirationTime().toInstant());
        return falta.isPositive() && falta.compareTo(VALIDADE) <= 0;
    }

    private JWK chave(String nome) {
        JWK conhecida = guardadas.getKeyByKeyId(nome);
        return conhecida == null ? procura(nome) : conhecida;
    }

    /**
     * Um nome desconhecido pode ser a entrada reiniciada, e vale perguntar de novo, mas poucas vezes: senão, cada prova inventada
     * viraria um pedido a ela. Quem traz uma chave conhecida não espera aqui.
     */
    private synchronized JWK procura(String nome) {
        JWK conhecida = guardadas.getKeyByKeyId(nome);
        if (conhecida == null && podeBuscar()) {
            try {
                guardadas = entrada.busca();
            } catch (IOException e) {
                LOG.warn("Não consegui as chaves da entrada", e);
            }
            conhecida = guardadas.getKeyByKeyId(nome);
        }
        return conhecida;
    }

    private boolean podeBuscar() {
        Instant agora = relogio.instant();
        buscas.removeIf(quando -> !quando.isAfter(agora.minus(JANELA)));
        if (buscas.size() >= BUSCAS_POR_JANELA) {
            return false;
        }
        return buscas.add(agora);
    }
}
