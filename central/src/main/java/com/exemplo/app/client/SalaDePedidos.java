package com.exemplo.app.client;

import com.exemplo.app.model.Pedido;
import com.exemplo.app.model.Prazo;
import com.exemplo.app.model.SalaSemResposta;
import java.math.BigDecimal;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Component
public class SalaDePedidos {

    private record Respondido(Long numero, String situacao, LocalDate data, BigDecimal valor) {

        boolean completo(long pedido) {
            return numero != null && numero == pedido && situacao != null && data != null && valor != null;
        }
    }

    private final Sala sala;
    private final JsonMapper json;

    SalaDePedidos(@Value("${porteiro.sala-pedidos}") String endereco, Assinatura assinatura, JsonMapper json) {
        this.sala = new Sala("sala-pedidos", endereco, assinatura);
        this.json = json;
    }

    /** Vazio quando o pedido não existe. Lança {@link SalaSemResposta} quando não dá para saber. */
    public Optional<Pedido> busca(long numero, Prazo prazo) {
        if (!sala.entra(prazo)) {
            throw new SalaSemResposta("a sala-pedidos está cheia");
        }
        try {
            HttpResponse<String> resposta = sala.pergunta("/pedidos/" + numero, prazo);
            return switch (resposta.statusCode()) {
                case 200 -> Optional.of(le(numero, resposta.body()));
                case 404 -> Optional.empty();
                default -> throw new SalaSemResposta("a sala-pedidos respondeu " + resposta.statusCode());
            };
        } finally {
            sala.sai();
        }
    }

    private Pedido le(long numero, String corpo) {
        try {
            Respondido r = json.readValue(corpo, Respondido.class);
            if (r != null && r.completo(numero)) {
                return new Pedido(numero, r.situacao(), r.data(), r.valor());
            }
        } catch (JacksonException e) {
            throw new SalaSemResposta("a sala-pedidos respondeu fora do formato", e);
        }
        throw new SalaSemResposta("a sala-pedidos respondeu sem todos os campos");
    }
}
