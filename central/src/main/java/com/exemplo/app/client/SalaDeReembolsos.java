package com.exemplo.app.client;

import com.exemplo.app.model.Pagamento;
import com.exemplo.app.model.Prazo;
import com.exemplo.app.model.SalaSemResposta;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Component
public class SalaDeReembolsos {

    /** O que a sala disse. Só {@code SEM_RESPOSTA} deixa a dúvida: demora, queda e erro dela não contam se pagou. */
    public enum Dito {
        PAGO, ENCERRADO, OUTROS_DADOS, PASSA_DO_PEDIDO, SEM_RESPOSTA
    }

    private static final Logger LOG = LoggerFactory.getLogger(SalaDeReembolsos.class);
    private static final Set<Integer> CONHECIDOS = Set.of(200, 409, 422);

    private final Sala sala;
    private final JsonMapper json;

    SalaDeReembolsos(@Value("${porteiro.sala-reembolsos}") String endereco, Assinatura assinatura, JsonMapper json) {
        this.sala = new Sala("sala-reembolsos", endereco, assinatura);
        this.json = json;
    }

    /** Um lugar na sala. Só com ele se fala com ela, e ele se pede antes de abrir a transação: a fila não prende conexão do banco. */
    public final class Vaga implements AutoCloseable {

        private Vaga() {
        }

        public Dito paga(Pagamento p, Prazo prazo) {
            return ordena("/pagamentos", json.writeValueAsString(Map.of("id", p.id(), "pedido", p.pedido(), "valor", p.valor().toPlainString(),
                    "valor_do_pedido", p.valorDoPedido().toPlainString())), prazo);
        }

        /** Se já pagou, a sala diz. Se não, este id nunca mais pode ser pago. */
        public Dito encerra(UUID pagamento, Prazo prazo) {
            return ordena("/pagamentos/" + pagamento + "/encerrar", "", prazo);
        }

        @Override
        public void close() {
            sala.sai();
        }
    }

    /** Vazio quando a sala continuou cheia. */
    public Optional<Vaga> vaga(Prazo prazo) {
        return sala.entra(prazo) ? Optional.of(new Vaga()) : Optional.empty();
    }

    private Dito ordena(String caminho, String corpo, Prazo prazo) {
        try {
            HttpResponse<String> resposta = sala.ordena(caminho, corpo, prazo);
            if (CONHECIDOS.contains(resposta.statusCode())) {
                return dito(json.readTree(resposta.body()).path("resultado").asString(""));
            }
            LOG.warn("A sala-reembolsos respondeu {}", resposta.statusCode());
        } catch (SalaSemResposta | JacksonException e) {
            LOG.warn("A sala-reembolsos não disse o que fez", e);
        }
        return Dito.SEM_RESPOSTA;
    }

    private static Dito dito(String resultado) {
        return switch (resultado) {
            case "pago" -> Dito.PAGO;
            case "encerrado" -> Dito.ENCERRADO;
            case "outros_dados" -> Dito.OUTROS_DADOS;
            case "passa_do_pedido" -> Dito.PASSA_DO_PEDIDO;
            default -> Dito.SEM_RESPOSTA;
        };
    }
}
