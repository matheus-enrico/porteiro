package com.exemplo.app.service;

import static com.exemplo.app.service.Texto.euros;

import com.exemplo.app.model.PedidoDeReembolso;
import com.exemplo.app.model.Quem;
import com.exemplo.app.model.Regras;
import com.exemplo.app.model.Solicitacao;
import com.exemplo.app.repository.PagamentoRepository;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Quanto ainda cabe num pedido e no dia de uma pessoa. Conta com o que a central mandou pagar, sem perguntar à sala. */
@Service
@Transactional(propagation = Propagation.MANDATORY)
class LimiteService {

    private final PagamentoRepository pagamentos;
    private final RegrasService regras;

    LimiteService(PagamentoRepository pagamentos, RegrasService regras) {
        this.pagamentos = pagamentos;
        this.regras = regras;
    }

    /** O que não deixa ser direto. Com {@code proibido}, nem uma aprovação resolve. */
    record Demais(boolean proibido, String motivo) {
    }

    /** Vazio quando pode ser pago já. Quem pergunta segura a pessoa e o pedido. */
    Optional<Demais> aoPedir(Quem quem, PedidoDeReembolso pedido, BigDecimal valorDoPedido, Instant agora) {
        Regras.Reembolso regra = regraDa(quem);
        BigDecimal soma = pedido.valor().add(pagamentos.somaComAbertas(pedido.pedido(), agora));
        Optional<String> naoCabe = naoCabe(soma, valorDoPedido, regra);
        if (naoCabe.isPresent()) {
            return naoCabe.map(motivo -> new Demais(true, motivo));
        }
        if (soma.compareTo(regra.valorDireto()) > 0) {
            return Optional.of(new Demais(false, "Passa de " + euros(regra.valorDireto()) + " no pedido"));
        }
        BigDecimal hoje = pagamentos.somaDiretaDesde(quem.pessoa(), comecoDoDia(agora));
        return hoje.add(pedido.valor()).compareTo(regras.agora().reembolsoDiretoPorDia()) > 0
                ? Optional.of(new Demais(false, "Já fez " + euros(hoje) + " diretos hoje")) : Optional.empty();
    }

    /** De novo, com as regras de agora. Soma só o que já foi pago, ou pode ter sido: outra solicitação aberta pode nunca ser aprovada. */
    Optional<String> aoAprovar(Solicitacao s, BigDecimal valorDoPedido) {
        return naoCabe(pagamentos.somaDoPedido(s.pedido()).add(s.valor()), valorDoPedido, regraDa(s.quemPediu()));
    }

    /** Por que o direto foi permitido. */
    String permitido(Quem quem) {
        return "Até " + euros(regraDa(quem).valorDireto()) + " no pedido";
    }

    Duration prazoDaAprovacao() {
        return Duration.ofMinutes(regras.agora().prazoDaSolicitacaoMinutos());
    }

    private Regras.Reembolso regraDa(Quem quem) {
        return regras.agora().reembolsoDe(quem.equipe().orElseThrow()).orElseThrow();
    }

    private static Optional<String> naoCabe(BigDecimal soma, BigDecimal valorDoPedido, Regras.Reembolso regra) {
        if (soma.compareTo(valorDoPedido) > 0) {
            return Optional.of("passa do valor do pedido, somando os reembolsos dele");
        }
        return soma.compareTo(regra.valorComAprovacao()) > 0
                ? Optional.of("passa de " + euros(regra.valorComAprovacao()) + " no pedido, e nem com aprovação é permitido") : Optional.empty();
    }

    private Instant comecoDoDia(Instant agora) {
        ZoneId fuso = regras.agora().fuso();
        return ZonedDateTime.ofInstant(agora, fuso).toLocalDate().atStartOfDay(fuso).toInstant();
    }
}
