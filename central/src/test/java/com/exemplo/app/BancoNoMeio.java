package com.exemplo.app;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Fica entre a central e o banco de verdade, para o teste derrubar ou travar só a conversa, e não o banco dos outros. */
public final class BancoNoMeio {

    private enum Modo { LIGADO, TRAVADO, PARADO }

    private final ServerSocket porta;
    private final String destino;
    private final int portaDoDestino;
    private final Set<Socket> abertos = ConcurrentHashMap.newKeySet();
    private Modo modo = Modo.LIGADO;

    public BancoNoMeio(String jdbc) {
        URI banco = URI.create(jdbc.substring("jdbc:".length()));
        destino = banco.getHost();
        portaDoDestino = banco.getPort() < 0 ? 5432 : banco.getPort();
        try {
            porta = new ServerSocket(0, 200, InetAddress.getLoopbackAddress());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        Thread.ofVirtual().start(this::aceita);
    }

    public String endereco(String jdbc) {
        return "jdbc:postgresql://127.0.0.1:" + porta.getLocalPort() + URI.create(jdbc.substring("jdbc:".length())).getPath();
    }

    /** Continua aceitando, mas nada passa: é o caso mais difícil, porque ninguém avisa que falhou. */
    public synchronized void trava() {
        modo = Modo.TRAVADO;
    }

    /** Derruba o que está aberto e recusa o que chega. */
    public synchronized void para() {
        modo = Modo.PARADO;
        derruba();
    }

    /** As conversas de antes caem, como quando o banco reinicia. */
    public synchronized void volta() {
        derruba();
        modo = Modo.LIGADO;
        notifyAll();
    }

    private void derruba() {
        abertos.forEach(BancoNoMeio::fecha);
        abertos.clear();
    }

    private void aceita() {
        while (true) {
            try {
                Socket central = porta.accept();
                synchronized (this) {
                    if (modo == Modo.PARADO) {
                        fecha(central);
                        continue;
                    }
                    abertos.add(central);
                }
                Socket banco = new Socket(destino, portaDoDestino);
                abertos.add(banco);
                Thread.ofVirtual().start(() -> passa(central, banco));
                Thread.ofVirtual().start(() -> passa(banco, central));
            } catch (IOException e) {
                return;
            }
        }
    }

    private void passa(Socket de, Socket para) {
        try (de; para) {
            InputStream entra = de.getInputStream();
            OutputStream sai = para.getOutputStream();
            byte[] pedaco = new byte[8192];
            for (int n = entra.read(pedaco); n >= 0; n = entra.read(pedaco)) {
                espera();
                sai.write(pedaco, 0, n);
            }
        } catch (IOException | InterruptedException e) {
            fecha(de);
        }
    }

    private synchronized void espera() throws InterruptedException {
        while (modo == Modo.TRAVADO) {
            wait();
        }
    }

    private static void fecha(Socket socket) {
        try {
            socket.close();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
