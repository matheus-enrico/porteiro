package com.exemplo.app.client;

import com.exemplo.app.model.Prazo;
import com.exemplo.app.model.SalaSemResposta;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * A conversa com uma sala: a prova, o tempo limite e quantas chamadas cabem de cada vez. Pagar prende uma conexão do banco enquanto
 * a sala responde: com o teto abaixo do número de conexões, uma sala lenta não para o resto.
 */
final class Sala {

    private static final int AO_MESMO_TEMPO = 20;
    private static final Duration ESPERA_DA_VAGA = Duration.ofMillis(500);
    private static final Duration ESPERA_DA_RESPOSTA = Duration.ofMillis(1500);

    private final String nome;
    private final String endereco;
    private final Assinatura assinatura;
    private final Semaphore vagas = new Semaphore(AO_MESMO_TEMPO, true);
    // Sempre HTTP/1.1: nenhuma sala fala HTTP/2, e a tentativa de mudar iria em cada pedido. E nunca pelo proxy do computador, que
    // veria a prova.
    private final HttpClient rede = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).proxy(HttpClient.Builder.NO_PROXY)
            .connectTimeout(ESPERA_DA_RESPOSTA).build();

    Sala(String nome, String endereco, Assinatura assinatura) {
        this.nome = nome;
        this.endereco = endereco;
        this.assinatura = assinatura;
    }

    /** Falso quando a sala continuou cheia. Quem entrou precisa sair. */
    boolean entra(Prazo prazo) {
        try {
            return vagas.tryAcquire(prazo.ate(ESPERA_DA_VAGA).toNanos(), TimeUnit.NANOSECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    void sai() {
        vagas.release();
    }

    HttpResponse<String> pergunta(String caminho, Prazo prazo) {
        return manda(HttpRequest.newBuilder().GET(), caminho, prazo);
    }

    HttpResponse<String> ordena(String caminho, String corpo, Prazo prazo) {
        return manda(HttpRequest.newBuilder().header("Content-Type", "application/json").POST(BodyPublishers.ofString(corpo)), caminho, prazo);
    }

    private HttpResponse<String> manda(HttpRequest.Builder pedido, String caminho, Prazo prazo) {
        HttpRequest pronto = pedido.uri(URI.create(endereco + caminho)).header("X-Prova", assinatura.prova(nome)).build();
        CompletableFuture<HttpResponse<String>> resposta = rede.sendAsync(pronto, BodyHandlers.ofString());
        try {
            // Aqui, e não no pedido: o limite de lá para de contar quando chega o cabeçalho, e o corpo poderia nunca vir.
            return resposta.get(prazo.ate(ESPERA_DA_RESPOSTA).toNanos(), TimeUnit.NANOSECONDS);
        } catch (TimeoutException | ExecutionException e) {
            resposta.cancel(true);
            throw new SalaSemResposta("a " + nome + " não respondeu", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            resposta.cancel(true);
            throw new SalaSemResposta("a espera pela " + nome + " foi interrompida", e);
        }
    }
}
