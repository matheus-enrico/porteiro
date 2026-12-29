package com.exemplo.app.controller;

import com.exemplo.app.controller.dto.LinhaDoHistorico;
import com.exemplo.app.controller.dto.PaginaDoHistorico;
import com.exemplo.app.controller.dto.PessoaSugerida;
import com.exemplo.app.model.EntradaInvalida;
import com.exemplo.app.model.Evento;
import com.exemplo.app.model.Ferramenta;
import com.exemplo.app.model.Linha;
import com.exemplo.app.model.Quem;
import com.exemplo.app.model.Regras;
import com.exemplo.app.service.AcessoService;
import com.exemplo.app.service.HistoricoService;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Só leitura, e só para a equipe que abre a tela de histórico. */
@RestController
@RequestMapping("/api/historico")
class HistoricoController {

    private static final int DIAS_MAXIMOS = 3660;
    private static final int TEXTO_MAXIMO = 100;

    private final HistoricoService historico;
    private final AcessoService acesso;
    private final Regras regras;

    HistoricoController(HistoricoService historico, AcessoService acesso, Regras regras) {
        this.historico = historico;
        this.acesso = acesso;
        this.regras = regras;
    }

    /** Os filtros aceitos são pessoa, ia, ferramenta e evento. Outro nome é ignorado. */
    @GetMapping
    PaginaDoHistorico pagina(@AuthenticationPrincipal Jwt cracha, @RequestParam(defaultValue = "7") int dias,
            @RequestParam(required = false) Long antes, @RequestParam(required = false) Long depois, @RequestParam Map<String, String> todos) {
        confere(cracha);
        if (dias < 1 || dias > DIAS_MAXIMOS) {
            throw new EntradaInvalida("dias vai de 1 a " + DIAS_MAXIMOS);
        }
        HistoricoService.Pagina pagina = historico.pagina(dias, filtros(todos), antes, depois);
        return new PaginaDoHistorico(pagina.linhas().stream().map(LinhaDoHistorico::de).toList(), pagina.maisNovas(), pagina.maisAntigas(),
                ias(), Stream.of(Ferramenta.values()).map(Ferramenta::nome).toList(), regras.fuso().getId());
    }

    /** O caminho da chamada desta linha: todas as etapas, da primeira à última. */
    @GetMapping("/{id}")
    List<LinhaDoHistorico> caminho(@AuthenticationPrincipal Jwt cracha, @PathVariable long id) {
        confere(cracha);
        List<Linha> etapas = historico.caminho(id);
        if (etapas.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Linha não encontrada.");
        }
        return etapas.stream().map(LinhaDoHistorico::de).toList();
    }

    @GetMapping("/pessoas")
    List<PessoaSugerida> pessoas(@AuthenticationPrincipal Jwt cracha, @RequestParam(defaultValue = "") String comeca) {
        confere(cracha);
        return historico.sugestoes(texto("comeca", comeca)).stream().map(p -> new PessoaSugerida(p.pessoa(), p.nome(), p.equipe())).toList();
    }

    private void confere(Jwt cracha) {
        Quem quem = Cracha.quem(cracha);
        acesso.exigePessoaLivre(quem);
        acesso.exigeTela(quem, "historico");
    }

    private static Map<String, String> filtros(Map<String, String> todos) {
        Map<String, String> filtros = new HashMap<>();
        for (String nome : List.of("pessoa", "ia", "ferramenta", "evento")) {
            String valor = todos.get(nome);
            if (valor != null && !valor.isBlank()) {
                filtros.put(nome, texto(nome, valor));
            }
        }
        if (filtros.containsKey("evento") && Evento.de(filtros.get("evento")).isEmpty()) {
            throw new EntradaInvalida("não conheço este evento");
        }
        return filtros;
    }

    /** O PostgreSQL não aceita o caractere zero em texto: sem isto, ele viraria erro do servidor. */
    private static String texto(String campo, String valor) {
        if (valor.length() > TEXTO_MAXIMO || valor.indexOf('\0') >= 0) {
            throw new EntradaInvalida("o campo " + campo + " não está no formato certo");
        }
        return valor;
    }

    private List<String> ias() {
        return regras.equipes().values().stream()
                .flatMap(e -> Stream.concat(e.consultarPedido() == null ? Stream.empty() : e.consultarPedido().ias().stream(),
                        e.reembolsarPedido() == null ? Stream.empty() : e.reembolsarPedido().ias().stream()))
                .distinct().sorted().toList();
    }
}
