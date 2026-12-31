package com.exemplo.app;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.SocketAddress;
import java.net.URI;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

/** O que o computador teria configurado: manda todo HTTP para um intermediário que não existe, e anota quem lhe perguntou. */
public final class IntermediarioDeMentira extends ProxySelector {

    private final ProxySelector deAntes = ProxySelector.getDefault();
    private final Queue<URI> perguntas = new ConcurrentLinkedQueue<>();

    public IntermediarioDeMentira() {
        setDefault(this);
    }

    public void sai() {
        setDefault(deAntes);
    }

    public List<URI> perguntas() {
        return List.copyOf(perguntas);
    }

    @Override
    public List<Proxy> select(URI destino) {
        // O banco também pergunta, com "socket://", e não é HTTP.
        if (!destino.getScheme().startsWith("http")) {
            return List.of(Proxy.NO_PROXY);
        }
        perguntas.add(destino);
        return List.of(new Proxy(Proxy.Type.HTTP, new InetSocketAddress("localhost", 1)));
    }

    @Override
    public void connectFailed(URI destino, SocketAddress intermediario, IOException erro) {
        // Quem falhou é quem conta.
    }
}
