package com.exemplo.app;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** Usa a sala pela rota, como a central. Cada teste inventa o seu pedido. */
@SpringBootTest
@AutoConfigureMockMvc
public abstract class SalaTeste {

    protected static final CentralDeMentira CENTRAL = new CentralDeMentira();
    private static final AtomicLong PROXIMO_PEDIDO = new AtomicLong(1_000_000);

    @Autowired
    protected MockMvc mvc;
    /** Com o papel que o programa usa, e não o do dono das tabelas. */
    @Autowired
    protected JdbcClient banco;

    @DynamicPropertySource
    static void central(DynamicPropertyRegistry propriedades) {
        propriedades.add("porteiro.central", CENTRAL::endereco);
    }

    protected static long pedidoNovo() {
        return PROXIMO_PEDIDO.incrementAndGet();
    }

    protected static String corpo(Object id, long pedido, String valor, String valorDoPedido) {
        return "{\"id\":\"%s\",\"pedido\":%d,\"valor\":\"%s\",\"valor_do_pedido\":\"%s\"}".formatted(id, pedido, valor, valorDoPedido);
    }

    protected MockHttpServletResponse envia(String caminho, String prova, String corpo) throws Exception {
        var pedido = post(caminho).contentType("application/json");
        if (prova != null) {
            pedido.header("X-Prova", prova);
        }
        MockHttpServletResponse resposta = mvc.perform(corpo == null ? pedido : pedido.content(corpo)).andReturn().getResponse();
        resposta.setCharacterEncoding("UTF-8");
        return resposta;
    }

    /** O código e o corpo, como "200 {...}". */
    protected String paga(UUID id, long pedido, String valor, String valorDoPedido) throws Exception {
        return junta(envia("/pagamentos", CENTRAL.prova(), corpo(id, pedido, valor, valorDoPedido)));
    }

    protected String encerra(UUID id) throws Exception {
        return junta(envia("/pagamentos/" + id + "/encerrar", CENTRAL.prova(), null));
    }

    private static String junta(MockHttpServletResponse resposta) throws Exception {
        return resposta.getStatus() + " " + resposta.getContentAsString();
    }

    protected String pago(long pedido) {
        return banco.sql("select coalesce(sum(valor), 0)::text from pagamentos where pedido = :p and resultado = 'pago'").param("p", pedido)
                .query(String.class).single();
    }

    protected int guardados(UUID id) {
        return banco.sql("select count(*) from pagamentos where id = :i").param("i", id).query(Integer.class).single();
    }

    /** Solta todas de uma vez, e devolve o que cada uma recebeu. */
    protected static <T> List<T> juntas(List<Callable<T>> tarefas) throws Exception {
        CyclicBarrier largada = new CyclicBarrier(tarefas.size());
        try (ExecutorService grupo = Executors.newFixedThreadPool(tarefas.size())) {
            List<Future<T>> futuras = tarefas.stream().map(t -> grupo.submit(() -> {
                largada.await();
                return t.call();
            })).toList();
            List<T> respostas = new ArrayList<>();
            for (Future<T> futura : futuras) {
                respostas.add(futura.get());
            }
            return respostas;
        }
    }
}
