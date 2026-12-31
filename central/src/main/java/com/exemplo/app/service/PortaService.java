package com.exemplo.app.service;

import com.exemplo.app.model.Chamada;
import com.exemplo.app.model.Evento;
import com.exemplo.app.model.Ferramenta;
import com.exemplo.app.model.Quem;
import com.exemplo.app.model.Regras;
import com.exemplo.app.model.Resposta;
import com.exemplo.app.repository.TravaRepository;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * O que toda chamada de IA confere no começo de cada transação. Uma chamada tem várias, porque a conversa com a sala fica fora
 * delas, e entre uma e outra pode ter entrado um bloqueio.
 */
@Service
@Transactional(propagation = Propagation.MANDATORY)
class PortaService {

    private final TravaRepository travas;
    private final AcessoService acesso;
    private final Regras regras;
    private final HistoricoService historico;

    PortaService(TravaRepository travas, AcessoService acesso, Regras regras, HistoricoService historico) {
        this.travas = travas;
        this.acesso = acesso;
        this.regras = regras;
        this.historico = historico;
    }

    /** A primeira vez. {@code erro} é o que há de errado nos campos, e só se conta a quem poderia usar a ferramenta. */
    Optional<Resposta> entra(Chamada chamada, Optional<String> erro) {
        Optional<Resposta> recusa = recusa(chamada).or(() -> erro.map(e -> nega(chamada, e)));
        historico.lembra(chamada.quem());
        return recusa;
    }

    /** Vazio quando nada impede. Se algo impede, a recusa já fica no histórico. */
    Optional<Resposta> recusa(Chamada chamada) {
        travas.acao();
        Optional<Ferramenta> ferramenta = Ferramenta.de(chamada.ferramenta());
        return acesso.bloqueio(chamada.quem(), chamada.ferramenta())
                .or(() -> ferramenta.isEmpty() ? Optional.of("esta ferramenta não existe") : regras.recusa(chamada.quem(), ferramenta.get()))
                .map(motivo -> nega(chamada, motivo));
    }

    Resposta nega(Chamada chamada, String motivo) {
        historico.registra(chamada.etapa(Evento.NEGADO, motivo));
        return Resposta.negado(motivo);
    }

    @Transactional(readOnly = true)
    List<String> ferramentas(Quem quem) {
        return Stream.of(Ferramenta.values())
                .filter(f -> regras.recusa(quem, f).isEmpty() && acesso.bloqueio(quem, f.nome()).isEmpty())
                .map(Ferramenta::nome).toList();
    }
}
