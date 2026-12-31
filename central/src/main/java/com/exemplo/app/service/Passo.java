package com.exemplo.app.service;

import com.exemplo.app.model.Pagamento;
import com.exemplo.app.model.Resposta;
import java.math.BigDecimal;
import java.util.Optional;

/** Até onde a chamada de reembolso chegou. */
sealed interface Passo {

    /** Já tem resposta. */
    record Respondida(Resposta resposta) implements Passo {
    }

    /** Nada em andamento nem pago com este id. O valor do pedido vem quando uma tentativa anterior já o perguntou. */
    record Livre(Optional<BigDecimal> valorDoPedido) implements Passo {
    }

    /** Outra chamada igual mandou pagar, e ainda não se sabe o resultado. */
    record EmAndamento(Pagamento pagamento) implements Passo {
    }

    /** Decidido e gravado agora. Falta mandar pagar. */
    record Direto(Pagamento pagamento) implements Passo {
    }
}
