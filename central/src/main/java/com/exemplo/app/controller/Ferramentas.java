package com.exemplo.app.controller;

import com.exemplo.app.model.Ferramenta;
import com.exemplo.app.model.Resposta;
import com.exemplo.app.service.ChamadaService;
import io.modelcontextprotocol.server.McpServer.StatelessSyncSpecification;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import io.modelcontextprotocol.spec.McpSchema.Tool;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.mcp.customizer.McpServerCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionException;
import tools.jackson.databind.json.JsonMapper;

/** O que a IA enxerga: nome, descrição e campos de cada ferramenta. As descrições não dizem os limites de ninguém. */
@Component
class Ferramentas {

    private static final Logger LOG = LoggerFactory.getLogger(Ferramentas.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Map<String, Object> PEDIDO = Map.of("type", "integer", "description", "Número do pedido, como 120");

    private final ChamadaService chamadas;

    Ferramentas(ChamadaService chamadas) {
        this.chamadas = chamadas;
    }

    @Bean
    List<SyncToolSpecification> ferramentasDoPorteiro() {
        return List.of(
                ferramenta(Ferramenta.CONSULTAR_PEDIDO, "Diz a situação, a data e o valor de um pedido da loja.", Map.of("pedido", PEDIDO)),
                ferramenta(Ferramenta.REEMBOLSAR_PEDIDO, """
                        Pede o reembolso de um pedido. Conforme as regras da empresa, ele é pago na hora, fica aguardando a aprovação de uma pessoa \
                        ou é negado. Se a resposta se perder, repita com o mesmo id: nunca é pago duas vezes.""",
                        Map.of("pedido", PEDIDO,
                                "valor", Map.of("type", "number", "description", "Valor em euros, com até duas casas decimais, como 50.00"),
                                "motivo", Map.of("type", "string", "maxLength", 300, "description", "Por que reembolsar, em até 300 letras"),
                                "id", Map.of("type", "string", "maxLength", 100, "description",
                                        "Id único deste reembolso, criado por você, como um UUID. Use outro para cada reembolso novo"))),
                ferramenta(Ferramenta.VER_SOLICITACAO, """
                        Diz a situação de um reembolso que ficou aguardando: aguardando, aprovada, negada, vencida, cancelada ou concluída. \
                        Só mostra as solicitações da própria pessoa.""",
                        Map.of("solicitacao", Map.of("type", "string", "description", "O campo solicitacao da resposta do reembolso"))));
    }

    /** Cada pessoa vê só o que pode usar. Os campos quem confere é a central, para a recusa entrar no histórico. */
    @Bean
    McpServerCustomizer<StatelessSyncSpecification> soOQueCadaUmPode() {
        return servidor -> servidor.validateToolInputs(false)
                .addToolFilter((contexto, ferramenta) -> chamadas.ferramentas(McpController.quem(contexto)).contains(ferramenta.name()));
    }

    private SyncToolSpecification ferramenta(Ferramenta qual, String descricao, Map<String, Object> campos) {
        Map<String, Object> formato = Map.of("type", "object", "properties", campos, "required", campos.keySet().stream().sorted().toList());
        return new SyncToolSpecification(Tool.builder(qual.nome(), formato).description(descricao).build(), (contexto, pedido) -> {
            try {
                return resultado(chamadas.chama(McpController.quem(contexto), qual.nome(), pedido.arguments() == null ? Map.of() : pedido.arguments()));
            } catch (DataAccessException | TransactionException e) {
                LOG.error("Uma chamada não foi feita, porque o banco falhou", e);
                return resultado(new Resposta("falhou", "Sistema fora do ar: nada foi feito. Tente de novo com o mesmo id.", null, null, null));
            }
        });
    }

    static CallToolResult resultado(Resposta resposta) {
        boolean erro = resposta.negada() || "falhou".equals(resposta.resultado());
        return CallToolResult.builder(List.of(TextContent.builder(JSON.writeValueAsString(resposta)).build())).isError(erro).build();
    }
}
