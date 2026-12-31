package com.exemplo.app.client;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.util.DefaultResourceRetriever;
import java.io.IOException;
import java.net.Proxy;
import java.net.URI;
import java.net.URL;
import java.text.ParseException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Busca as chaves públicas da entrada no endereço configurado, que é o único lugar de onde uma chave é aceita. */
@Component
public class ChavesDaEntrada {

    private static final int ESPERA_MS = 500;
    private static final int TAMANHO_MAXIMO = 64 * 1024;

    private final URL endereco;
    private final DefaultResourceRetriever rede = new DefaultResourceRetriever(ESPERA_MS, ESPERA_MS, TAMANHO_MAXIMO);

    ChavesDaEntrada(@Value("${porteiro.entrada-por-dentro}") String entrada) throws IOException {
        rede.setProxy(Proxy.NO_PROXY); // nunca pelo proxy do computador: a chave trocada no caminho valeria como a certa
        this.endereco = URI.create(entrada + "/interno/chaves").toURL();
    }

    public JWKSet busca() throws IOException {
        try {
            return JWKSet.parse(rede.retrieveResource(endereco).getContent());
        } catch (ParseException e) {
            throw new IOException("a entrada não respondeu com chaves", e);
        }
    }
}
