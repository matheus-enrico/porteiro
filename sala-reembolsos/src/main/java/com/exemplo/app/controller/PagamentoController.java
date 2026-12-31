package com.exemplo.app.controller;

import com.exemplo.app.controller.dto.PedidoDePagamento;
import com.exemplo.app.controller.dto.Respondido;
import com.exemplo.app.model.Pagamento;
import com.exemplo.app.model.Resultado;
import com.exemplo.app.service.PagamentoService;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Só chega aqui quem trouxe a prova da central: quem confere é {@code SoDaCentral}. */
@RestController
@RequestMapping("/pagamentos")
class PagamentoController {

    private final PagamentoService pagamentos;

    PagamentoController(PagamentoService pagamentos) {
        this.pagamentos = pagamentos;
    }

    @PostMapping
    ResponseEntity<Respondido> paga(@Valid @RequestBody PedidoDePagamento p) {
        Resultado resultado = pagamentos.paga(new Pagamento(p.id(), p.pedido(), new BigDecimal(p.valor()), new BigDecimal(p.valorDoPedido())));
        HttpStatus codigo = switch (resultado) {
            case PAGO -> HttpStatus.OK;
            case ENCERRADO, OUTROS_DADOS -> HttpStatus.CONFLICT;
            case PASSA_DO_PEDIDO -> HttpStatus.UNPROCESSABLE_CONTENT;
        };
        return ResponseEntity.status(codigo).body(new Respondido(resultado.nome()));
    }

    @PostMapping("/{id}/encerrar")
    Respondido encerra(@PathVariable UUID id) {
        return new Respondido(pagamentos.encerra(id).nome());
    }
}
