package com.exemplo.app.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.exemplo.app.AppApplication;
import com.exemplo.app.model.Regras;
import com.exemplo.app.model.RegrasInvalidas;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.SpringApplication;

class LeitorDeRegrasTests {

    private static final Path OFICIAL = Path.of("politicas.yaml");

    @TempDir
    private Path pasta;

    private Path com(String de, String para) throws Exception {
        String texto = Files.readString(OFICIAL);
        assertThat(texto).contains(de);
        return Files.writeString(pasta.resolve("politicas.yaml"), texto.replace(de, para));
    }

    @Test
    void oArquivoDaDemonstracaoVale() {
        Regras regras = LeitorDeRegras.le(OFICIAL);
        assertThat(regras.equipes().get("gerencia").reembolsarPedido().valorDireto()).isEqualByComparingTo("200");
        assertThat(regras.reembolsoDiretoPorDia()).isEqualByComparingTo("1000");
        assertThat(regras.prazoDaSolicitacaoMinutos()).isEqualTo(30);
    }

    @Test
    void mudarOArquivoMudaAVersao() throws Exception {
        assertThat(LeitorDeRegras.le(com("valor_direto: 200.00", "valor_direto: 100.00")).versao()).isNotEqualTo(LeitorDeRegras.le(OFICIAL).versao());
    }

    /** O resumo é do conteúdo, e não das letras do arquivo. */
    @Test
    void comentarioEspacoEOrdemNaoMudamAVersao() throws Exception {
        String oficial = LeitorDeRegras.le(OFICIAL).versao();
        assertThat(oficial).hasSize(12);
        assertThat(LeitorDeRegras.le(com("# Quais equipes abrem cada tela do painel.", "#\n\n")).versao()).isEqualTo(oficial);
        assertThat(LeitorDeRegras.le(com("[gerencia, direcao, seguranca]", "[ seguranca,direcao, gerencia ]")).versao()).isEqualTo(oficial);
        assertThat(LeitorDeRegras.le(com("[claude-code, codex, assistente]", "[assistente, codex, claude-code, codex]")).versao()).isEqualTo(oficial);
        assertThat(LeitorDeRegras.le(com("valor_direto: 200.00", "valor_direto: 2e2")).versao()).isEqualTo(oficial);
        assertThat(LeitorDeRegras.le(comAFrequenciaNoFim()).versao()).isEqualTo(oficial);
    }

    private Path comAFrequenciaNoFim() throws Exception {
        String texto = Files.readString(OFICIAL).replaceFirst("(?m)^chamadas_por_minuto: 60.*$", "");
        return Files.writeString(pasta.resolve("politicas.yaml"), texto + "\nchamadas_por_minuto: 60\n");
    }

    @Test
    void oMaximoDeCadaNumeroValeE51EquipesNao() throws Exception {
        assertThat(LeitorDeRegras.le(com("valor_com_aprovacao: 1000.00", "valor_com_aprovacao: 1000000.00"))).isNotNull();
        assertThat(LeitorDeRegras.le(com("chamadas_por_minuto: 60", "chamadas_por_minuto: 10000")).chamadasPorMinuto()).isEqualTo(10_000);
        StringBuilder equipes = new StringBuilder("  auditoria: {}");
        for (int i = 6; i <= 50; i++) {
            equipes.append("\n  equipe").append(i).append(": {}");
        }
        assertThat(LeitorDeRegras.le(com("  auditoria: {}", equipes.toString())).equipes()).hasSize(50);
        Path demais = com("  auditoria: {}", equipes + "\n  mais: {}");
        assertThatThrownBy(() -> LeitorDeRegras.le(demais)).hasMessageContaining("campo equipes: passa de 50");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "valor_direto: 200.00      | valor_dirto: 200.00         | campo equipes.gerencia.reembolsar_pedido.valor_dirto: campo desconhecido",
        "valor_direto: 200.00      | valor_direto: -1            | campo equipes.gerencia.reembolsar_pedido.valor_direto: não pode ser negativo",
        "valor_direto: 200.00      | valor_direto: 1000.01       | campo equipes.gerencia.reembolsar_pedido.valor_direto: é maior que valor_com_aprovacao",
        "valor_direto: 200.00      | valor_direto: 1.005         | campo equipes.gerencia.reembolsar_pedido.valor_direto: tem mais de duas casas",
        "valor_direto: 200.00      | valor_direto: muito         | linha 36, campo equipes.gerencia.reembolsar_pedido.valor_direto: valor ou formato errado",
        "valor_direto: 200.00      | valor_direto:               | campo equipes.gerencia.reembolsar_pedido.valor_direto: falta este campo",
        "aprovadores: direcao      | aprovadores: chefia         | campo equipes.gerencia.reembolsar_pedido.aprovadores: a equipe chefia não existe",
        "historico: [auditoria]    | historico: [contas]         | campo telas.historico: a equipe contas não existe",
        "'  direcao: {}'           | '  direcao:'                | campo equipes.direcao: está vazio",
        "ias: [claude-code, assistente] | ias: []                   | campo equipes.gerencia.reembolsar_pedido.ias: precisa de pelo menos um nome",
        "ver_solicitacao:          | ver_solicitacoes:           | campo equipes.gerencia.ver_solicitacoes: campo desconhecido",
        "fuso: Europe/Lisbon       | fuso: Lisboa                | campo fuso: não conheço Lisboa",
        "chamadas_por_minuto: 60   | chamadas_por_minuto: 0      | campo chamadas_por_minuto: precisa ser maior que zero",
        "chamadas_por_minuto: 60   | chamadas_por_minuto: 60.9   | linha 7, campo chamadas_por_minuto: valor ou formato errado",
        "prazo_da_solicitacao_minutos: 30 | prazo_da_solicitacao_minutos: 30.0 | campo prazo_da_solicitacao_minutos: valor ou formato errado",
        "reembolso_direto_por_dia: | reembolso_direto_por_mes:   | campo reembolso_direto_por_mes: campo desconhecido",
        "tokens_por_pessoa_por_dia: 100000 | tokens_por_pessoa_por_dia: -1     | campo gastos.tokens_por_pessoa_por_dia: não pode ser negativo",
        "tokens_por_pessoa_por_dia: 100000 | tokens_por_pessoa_por_dia: 10.5   | campo gastos.tokens_por_pessoa_por_dia: valor ou formato errado",
        "tokens_por_pessoa_por_dia: 100000 | tokens_por_pessoa_por_dia: muitos | campo gastos.tokens_por_pessoa_por_dia: valor ou formato errado",
        "tokens_por_pessoa_por_dia: 100000 | tokens_por_pessoa_por_dia:        | campo gastos.tokens_por_pessoa_por_dia: falta este campo",
        "tokens_por_pessoa_por_dia: 100000 | tokens_por_dia: 1                 | campo gastos.tokens_por_dia: campo desconhecido",
        "assistente: [suporte, gerencia] | assistente: [vendas]    | campo telas.assistente: a equipe vendas não existe",
        "gastos: [auditoria, gerencia] | gastos: [vendas]          | campo telas.gastos: a equipe vendas não existe",
        "'  auditoria: {}'         | '  suporte: {}'             | linha 42",
        "'  regras: [gerencia'     | '  # regras: [gerencia'     | campo telas.regras: falta este campo",
        "'  regras: [gerencia, direcao, seguranca]' | '  regras: []' | campo telas.regras: precisa de pelo menos um nome",
        "'aprovadores_das_regras: [' | '# ['                     | campo aprovadores_das_regras: falta este campo",
        "aprovadores_das_regras: [direcao, seguranca] | aprovadores_das_regras: []       | campo aprovadores_das_regras: precisa de pelo menos um nome",
        "aprovadores_das_regras: [direcao, seguranca] | aprovadores_das_regras: [chefia] | campo aprovadores_das_regras: a equipe chefia não existe",
        "aprovadores_das_regras: [direcao, seguranca] | aprovadores_das_regras: [auditoria] | campo aprovadores_das_regras: a equipe auditoria não abre a tela de regras",
        "'  regras: [gerencia, '   | '  regras: [vendas, '       | campo telas.regras: a equipe vendas não existe",
        "aprovacoes: [direcao]     | aprovacoes: [auditoria]     | campo telas.aprovacoes: falta a equipe direcao, que aprova os reembolsos de gerencia",
        "valor_com_aprovacao: 1000.00 | valor_com_aprovacao: 1000000.01 | campo equipes.gerencia.reembolsar_pedido.valor_com_aprovacao: passa de 1.000.000,00",
        "valor_com_aprovacao: 1000.00 | valor_com_aprovacao: 1e999999999 | campo equipes.gerencia.reembolsar_pedido.valor_com_aprovacao: passa de 1.000.000,00",
        "valor_direto: 200.00      | valor_direto: 1e-999999999  | campo equipes.gerencia.reembolsar_pedido.valor_direto: tem mais de duas casas",
        "reembolso_direto_por_dia: 1000.00 | reembolso_direto_por_dia: 1000000.01 | campo reembolso_direto_por_dia: passa de 1.000.000,00",
        "prazo_da_solicitacao_minutos: 30 | prazo_da_solicitacao_minutos: 10081 | campo prazo_da_solicitacao_minutos: passa de 10.080",
        "chamadas_por_minuto: 60   | chamadas_por_minuto: 10001  | campo chamadas_por_minuto: passa de 10.000",
        "chamadas_por_minuto: 60   | chamadas_por_minuto: 1e999999999 | campo chamadas_por_minuto: valor ou formato errado",
        "tokens_por_pessoa_por_dia: 100000 | tokens_por_pessoa_por_dia: 1000000001 | campo gastos.tokens_por_pessoa_por_dia: passa de 1.000.000.000",
        "'  auditoria: {}'         | '  \"a\\nb\": {}'          | campo equipes: um nome tem quebra de linha",
        "'  auditoria: {}'         | '  \" \": {}'              | campo equipes: um nome está em branco",
        "'  auditoria: {}'         | '  abcdefghijklmnopqrstuvwxyzabcdefghijklmnopqrstuvwxy: {}' | campo equipes: um nome passa de 50 letras",
        "ias: [claude-code, assistente] | ias: [abcdefghijklmnopqrstuvwxyzabcdefghijklmnopqrstuvwxy] | reembolsar_pedido.ias: um nome passa de 50 letras",
        "ias: [claude-code, assistente] | ias: [a1,a2,a3,a4,a5,a6,a7,a8,a9,a10,a11,a12,a13,a14,a15,a16,a17,a18,a19,a20,a21] | reembolsar_pedido.ias: passa de 20",
        "telas:                    | 'telas: ['                  | linha"})
    void arquivoErradoDizALinhaOuOCampo(String de, String para, String mensagem) throws Exception {
        Path arquivo = com(de, para);
        assertThatThrownBy(() -> LeitorDeRegras.le(arquivo)).isInstanceOf(RegrasInvalidas.class)
                .hasMessageStartingWith("politicas.yaml, ").hasMessageContaining(mensagem);
    }

    @Test
    void semGastosNaoValeETetoZeroVale() throws Exception {
        Path sem = com("gastos:\n  tokens_por_pessoa_por_dia: 100000", "");
        assertThatThrownBy(() -> LeitorDeRegras.le(sem)).hasMessageContaining("campo gastos: falta este campo");
        assertThat(LeitorDeRegras.le(com("tokens_por_pessoa_por_dia: 100000", "tokens_por_pessoa_por_dia: 0")).tokensPorPessoaPorDia()).isZero();
        assertThat(LeitorDeRegras.le(OFICIAL).tokensPorPessoaPorDia()).isEqualTo(100_000);
    }

    @Test
    void vazioOuInexistenteTambemNaoVale() throws Exception {
        Path vazio = Files.writeString(pasta.resolve("politicas.yaml"), "");
        assertThatThrownBy(() -> LeitorDeRegras.le(vazio)).isInstanceOf(RegrasInvalidas.class);
        assertThatThrownBy(() -> LeitorDeRegras.le(pasta.resolve("nada.yaml"))).hasMessageContaining("não consegui ler");
    }

    @Test
    void aCentralNaoIniciaComORegraErrada() throws Exception {
        Path arquivo = com("valor_direto: 200.00", "valor_direto: -1");
        assertThatThrownBy(() -> SpringApplication.run(AppApplication.class, "--porteiro.politicas=" + arquivo, "--server.port=0"))
                .hasRootCauseMessage("politicas.yaml, campo equipes.gerencia.reembolsar_pedido.valor_direto: não pode ser negativo");
    }
}
