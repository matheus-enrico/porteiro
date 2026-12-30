package com.exemplo.app.service;

import com.exemplo.app.model.Chamada;
import com.exemplo.app.model.EntradaInvalida;
import com.exemplo.app.model.Evento;
import com.exemplo.app.model.Ferramenta;
import com.exemplo.app.model.Pedido;
import com.exemplo.app.model.Quem;
import com.exemplo.app.model.Regras;
import com.exemplo.app.model.Resposta;
import com.exemplo.app.repository.TravaRepository;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** O caminho de toda chamada de uma IA: bloqueios, regras, dados e só então a ação. Tudo na mesma transação que grava o histórico. */
@Service
public class ChamadaService {

    static final int NOME_MAXIMO = 60;

    private final TravaRepository travas;
    private final AcessoService acesso;
    private final Regras regras;
    private final LojaService loja;
    private final ReembolsoService reembolsos;
    private final HistoricoService historico;
    private final FalhaService falhas;

    ChamadaService(TravaRepository travas, AcessoService acesso, Regras regras, LojaService loja, ReembolsoService reembolsos,
            HistoricoService historico, FalhaService falhas) {
        this.travas = travas;
        this.acesso = acesso;
        this.regras = regras;
        this.loja = loja;
        this.reembolsos = reembolsos;
        this.historico = historico;
        this.falhas = falhas;
    }

    public Resposta chama(Quem quem, String nome, Map<String, Object> campos) {
        return falhas.vigia(quem, nome, campos, () -> decide(quem, nome, campos));
    }

    private Resposta decide(Quem quem, String nome, Map<String, Object> campos) {
        travas.acao();
        historico.lembra(quem);
        Chamada chamada = new Chamada(UUID.randomUUID(), quem, Texto.curto(nome, NOME_MAXIMO), Entrada.paraHistorico(campos));
        Optional<Ferramenta> ferramenta = Ferramenta.de(nome);
        Optional<String> recusa = acesso.bloqueio(quem, chamada.ferramenta())
                .or(() -> ferramenta.isEmpty() ? Optional.of("esta ferramenta não existe") : regras.recusa(quem, ferramenta.get()));
        if (recusa.isPresent()) {
            return nega(chamada, recusa.get());
        }
        try {
            return switch (ferramenta.orElseThrow()) {
                case CONSULTAR_PEDIDO -> consulta(chamada, Entrada.pedido(campos));
                case VER_SOLICITACAO -> reembolsos.ve(chamada, Entrada.solicitacao(campos));
                case REEMBOLSAR_PEDIDO -> reembolsos.executa(chamada, Entrada.reembolso(campos));
            };
        } catch (EntradaInvalida e) {
            return nega(chamada, e.getMessage());
        }
    }

    /** As ferramentas que a pessoa pode usar agora com esta IA. */
    @Transactional(readOnly = true)
    public List<String> ferramentas(Quem quem) {
        return Stream.of(Ferramenta.values())
                .filter(f -> regras.recusa(quem, f).isEmpty() && acesso.bloqueio(quem, f.nome()).isEmpty())
                .map(Ferramenta::nome).toList();
    }

    private Resposta consulta(Chamada chamada, long numero) {
        Optional<Pedido> pedido = loja.consulta(numero);
        if (pedido.isEmpty()) {
            return nega(chamada, "pedido não encontrado");
        }
        historico.registra(chamada.etapa(Evento.PERMITIDO, "A equipe " + chamada.quem().equipe().orElseThrow() + " pode consultar"));
        historico.registra(chamada.etapa(Evento.CONCLUIDO, "Situação, data e valor devolvidos"));
        return Resposta.consulta(pedido.get());
    }

    private Resposta nega(Chamada chamada, String motivo) {
        historico.registra(chamada.etapa(Evento.NEGADO, motivo));
        return Resposta.negado(motivo);
    }
}
