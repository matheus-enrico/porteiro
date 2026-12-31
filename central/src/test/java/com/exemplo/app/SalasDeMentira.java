package com.exemplo.app;

import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** As duas salas num servidor só, com o mesmo contrato das de verdade. Param, demoram e perdem a resposta quando o teste manda. */
public final class SalasDeMentira {

    /** {@code MUDA} aceita o pedido, não faz nada e não responde. {@code PERDE_A_RESPOSTA} faz, e quem pediu não fica sabendo. {@code LIXO} responde o que ninguém entende. */
    public enum Modo { NORMAL, FORA, MUDA, PERDE_A_RESPOSTA, LIXO }

    private record Pago(long pedido, BigDecimal valor) {
    }

    private record Dito(int codigo, String corpo) {
    }

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final Map<Long, String> pedidos = new ConcurrentHashMap<>(Map.of(120L, "480.00", 150L, "2400.00", 151L, "3200.00"));
    private final Map<UUID, Pago> pagos = new ConcurrentHashMap<>();
    private final Set<UUID> encerrados = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Integer> mandados = new ConcurrentHashMap<>();
    private final AtomicInteger consultas = new AtomicInteger();
    private final HttpServer servidor;
    private volatile Modo consulta = Modo.NORMAL;
    private volatile Modo pagar = Modo.NORMAL;
    private volatile Modo encerrar = Modo.NORMAL;
    private volatile Runnable antesDePagar = () -> { };
    private volatile Runnable antesDeConsultar = () -> { };
    private volatile Runnable antesDeEncerrar = () -> { };
    private volatile String ultimaProva;

    public SalasDeMentira() {
        // Sem isto, o servidor do Java espera 40 ms para mandar uma resposta curta.
        System.setProperty("sun.net.httpserver.nodelay", "true");
        try {
            servidor = HttpServer.create(new InetSocketAddress("localhost", 0), 200);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        servidor.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        servidor.createContext("/pedidos/", troca -> atende(troca, "sala-pedidos", consulta, () -> consulta(ultimo(troca, 2))));
        servidor.createContext("/pagamentos", troca -> {
            if (troca.getRequestURI().getPath().endsWith("/encerrar")) {
                atende(troca, "sala-reembolsos", encerrar, () -> encerra(UUID.fromString(ultimo(troca, 2))));
            } else {
                atende(troca, "sala-reembolsos", pagar, () -> paga(JSON.readTree(troca.getRequestBody())));
            }
        });
        servidor.start();
    }

    public String endereco() {
        return "http://localhost:" + servidor.getAddress().getPort();
    }

    public void consulta(Modo modo) {
        consulta = modo;
    }

    public void pagar(Modo modo) {
        pagar = modo;
    }

    public void encerrar(Modo modo) {
        encerrar = modo;
    }

    /** Corre dentro da sala, com a central já à espera. */
    public void antesDePagar(Runnable acao) {
        antesDePagar = acao;
    }

    public void antesDeConsultar(Runnable acao) {
        antesDeConsultar = acao;
    }

    public void antesDeEncerrar(Runnable acao) {
        antesDeEncerrar = acao;
    }

    public void tudoNormal() {
        consulta = Modo.NORMAL;
        pagar = Modo.NORMAL;
        encerrar = Modo.NORMAL;
        antesDePagar = () -> { };
        antesDeConsultar = () -> { };
        antesDeEncerrar = () -> { };
    }

    public void pedido(long numero, String valor) {
        pedidos.put(numero, valor);
    }

    public BigDecimal valorDoPedido(long numero) {
        return new BigDecimal(pedidos.get(numero));
    }

    /** Um pagamento de antes do teste. */
    public void jaPagou(UUID id, long pedido, BigDecimal valor) {
        pagos.put(id, new Pago(pedido, valor));
    }

    public boolean pagou(UUID id) {
        return pagos.containsKey(id);
    }

    public boolean encerrou(UUID id) {
        return encerrados.contains(id);
    }

    /** Quantas ordens de pagar chegaram com estes ids. */
    public int ordensDePagar(List<UUID> ids) {
        return ids.stream().mapToInt(id -> mandados.getOrDefault(id, 0)).sum();
    }

    public int consultas() {
        return consultas.get();
    }

    public BigDecimal pagoNoPedido(long pedido) {
        return pagos.values().stream().filter(p -> p.pedido() == pedido).map(Pago::valor).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public String ultimaProva() {
        return ultimaProva;
    }

    private interface Trabalho {
        Dito faz() throws IOException;
    }

    private void atende(HttpExchange troca, String sala, Modo modo, Trabalho trabalho) throws IOException {
        String prova = troca.getRequestHeaders().getFirst("X-Prova");
        if (!serve(prova, sala)) {
            responde(troca, new Dito(401, "{}"));
            troca.close();
            return;
        }
        ultimaProva = prova;
        switch (modo) {
            case NORMAL -> responde(troca, trabalho.faz());
            case FORA -> responde(troca, new Dito(503, "{}"));
            case LIXO -> responde(troca, new Dito(200, "{}"));
            case MUDA -> demora();
            case PERDE_A_RESPOSTA -> trabalho.faz();
        }
        troca.close();
    }

    /** A assinatura quem confere são as salas de verdade, nos testes delas e em SalasContratoTests. */
    private static boolean serve(String prova, String sala) {
        try {
            var dados = SignedJWT.parse(prova == null ? "" : prova).getJWTClaimsSet();
            return "central".equals(dados.getIssuer()) && List.of(sala).equals(dados.getAudience()) && dados.getExpirationTime().after(new Date());
        } catch (ParseException e) {
            return false;
        }
    }

    private Dito consulta(String numero) {
        consultas.incrementAndGet();
        antesDeConsultar.run();
        String valor = pedidos.get(Long.parseLong(numero));
        return valor == null ? new Dito(404, "{}")
                : new Dito(200, "{\"numero\":%s,\"situacao\":\"entregue\",\"data\":\"2026-12-02\",\"valor\":\"%s\"}".formatted(numero, valor));
    }

    private Dito paga(JsonNode corpo) {
        UUID id = UUID.fromString(corpo.path("id").asString());
        mandados.merge(id, 1, Integer::sum);
        antesDePagar.run();
        Pago novo = new Pago(corpo.path("pedido").asLong(), new BigDecimal(corpo.path("valor").asString()));
        synchronized (pagos) {
            if (encerrados.contains(id)) {
                return dito(409, "encerrado");
            }
            if (!pagos.containsKey(id) && pagoNoPedido(novo.pedido()).add(novo.valor()).compareTo(new BigDecimal(corpo.path("valor_do_pedido").asString())) > 0) {
                return dito(422, "passa_do_pedido");
            }
            return novo.equals(pagos.computeIfAbsent(id, i -> novo)) ? dito(200, "pago") : dito(409, "outros_dados");
        }
    }

    private Dito encerra(UUID id) {
        antesDeEncerrar.run();
        synchronized (pagos) {
            if (pagos.containsKey(id)) {
                return dito(200, "pago");
            }
            encerrados.add(id);
            return dito(200, "encerrado");
        }
    }

    private static Dito dito(int codigo, String resultado) {
        return new Dito(codigo, "{\"resultado\":\"" + resultado + "\"}");
    }

    private static String ultimo(HttpExchange troca, int parte) {
        return troca.getRequestURI().getPath().split("/")[parte];
    }

    private static void responde(HttpExchange troca, Dito dito) throws IOException {
        byte[] bytes = dito.corpo().getBytes(StandardCharsets.UTF_8);
        troca.getResponseHeaders().add("Content-Type", "application/json");
        troca.sendResponseHeaders(dito.codigo(), bytes.length);
        troca.getResponseBody().write(bytes);
    }

    private static void demora() {
        try {
            Thread.sleep(4000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
