package com.exemplo.app.service;

import com.exemplo.app.client.SalaDePedidos;
import com.exemplo.app.model.Chamada;
import com.exemplo.app.model.EntradaInvalida;
import com.exemplo.app.model.Evento;
import com.exemplo.app.model.Ferramenta;
import com.exemplo.app.model.Pedido;
import com.exemplo.app.model.PedidoDeReembolso;
import com.exemplo.app.model.Prazo;
import com.exemplo.app.model.Quem;
import com.exemplo.app.model.Resposta;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** O caminho de toda chamada de uma IA: bloqueios, regras, dados e só então a ação. A decisão é gravada antes de se falar com a sala. */
@Service
public class ChamadaService {

    static final int NOME_MAXIMO = 60;
    /** A entrada espera 4,5 segundos, e a resposta sai antes disso. Cabe esclarecer e pagar; a sobra é para o banco e para a rede. */
    static final Duration PRAZO = Duration.ofMillis(4000);

    private final PortaService porta;
    private final SalaDePedidos pedidos;
    private final ReembolsoService reembolsos;
    private final PedidoDeAprovacaoService aprovacoes;
    private final HistoricoService historico;
    private final FalhaService falhas;
    private final TransactionTemplate transacao;

    ChamadaService(PortaService porta, SalaDePedidos pedidos, ReembolsoService reembolsos, PedidoDeAprovacaoService aprovacoes,
            HistoricoService historico, FalhaService falhas, TransactionTemplate transacao) {
        this.porta = porta;
        this.pedidos = pedidos;
        this.reembolsos = reembolsos;
        this.aprovacoes = aprovacoes;
        this.historico = historico;
        this.falhas = falhas;
        this.transacao = transacao;
    }

    /** O que fazer se a porta deixar. Com {@code erro}, ela não deixa. */
    private record Lida(Chamada chamada, Optional<String> erro, Supplier<Resposta> acao) {
    }

    public Resposta chama(Quem quem, String nome, Map<String, Object> campos) {
        Lida lida = le(new Chamada(UUID.randomUUID(), quem, Texto.curto(nome, NOME_MAXIMO), Entrada.paraHistorico(campos)), nome, campos);
        return falhas.vigia(lida.chamada(), () -> {
            Optional<Resposta> recusa = transacao.execute(t -> porta.entra(lida.chamada(), lida.erro()));
            return recusa.orElseGet(lida.acao());
        });
    }

    private Lida le(Chamada chamada, String nome, Map<String, Object> campos) {
        Prazo prazo = Prazo.de(PRAZO);
        try {
            return switch (Ferramenta.de(nome).orElseThrow(() -> new EntradaInvalida("esta ferramenta não existe"))) {
                case CONSULTAR_PEDIDO -> {
                    long numero = Entrada.pedido(campos);
                    yield new Lida(chamada, Optional.empty(), () -> consulta(chamada, numero, prazo));
                }
                case VER_SOLICITACAO -> {
                    UUID id = Entrada.solicitacao(campos);
                    yield new Lida(chamada, Optional.empty(), () -> transacao.execute(t -> aprovacoes.ve(chamada, id)));
                }
                case REEMBOLSAR_PEDIDO -> {
                    PedidoDeReembolso pedido = Entrada.reembolso(campos);
                    Chamada comOId = chamada.comId(PagamentoService.idNoHistorico(chamada.quem().pessoa(), pedido.idChamada()));
                    yield new Lida(comOId, Optional.empty(), () -> reembolsos.executa(comOId, pedido, prazo));
                }
            };
        } catch (EntradaInvalida e) {
            return new Lida(chamada, Optional.of(e.getMessage()), () -> Resposta.negado(e.getMessage()));
        }
    }

    /** As ferramentas que a pessoa pode usar agora com esta IA. */
    public List<String> ferramentas(Quem quem) {
        return porta.ferramentas(quem);
    }

    private Resposta consulta(Chamada chamada, long numero, Prazo prazo) {
        Optional<Resposta> recusa = transacao.execute(t -> {
            Optional<Resposta> agora = porta.recusa(chamada);
            if (agora.isEmpty()) {
                historico.registra(chamada.etapa(Evento.PERMITIDO, "A equipe " + chamada.quem().equipe().orElseThrow() + " pode consultar"));
            }
            return agora;
        });
        if (recusa.isPresent()) {
            return recusa.get();
        }
        Optional<Pedido> pedido = pedidos.busca(numero, prazo);
        return transacao.execute(t -> {
            if (pedido.isEmpty()) {
                return porta.nega(chamada, "pedido não encontrado");
            }
            historico.registra(chamada.etapa(Evento.CONCLUIDO, "Situação, data e valor devolvidos"));
            return Resposta.consulta(pedido.get());
        });
    }
}
