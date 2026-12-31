package com.exemplo.app.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.exemplo.app.AppApplication;
import com.exemplo.app.PorteiroTeste;
import com.exemplo.app.model.Regras;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** Que regras valem quando a central inicia: as do arquivo ou as do banco. Cada teste a inicia várias vezes sobre o mesmo banco. */
class InicioDasRegrasTests {

    private static final class Bancos extends PorteiroTeste {
        static String novo() {
            return bancoNovo("inicio");
        }
    }

    @TempDir
    private Path pasta;
    private String endereco;
    private JdbcClient banco;

    @BeforeEach
    void bancoVazio() {
        endereco = Bancos.novo();
        banco = JdbcClient.create(new DriverManagerDataSource(endereco, System.getenv("SPRING_DATASOURCE_USERNAME"), ""));
    }

    private Path arquivo(String de, String para) throws Exception {
        String texto = Files.readString(Path.of("politicas.yaml"));
        assertThat(texto).contains(de);
        return Files.writeString(pasta.resolve("politicas.yaml"), texto.replace(de, para));
    }

    /** Inicia, diz o limite direto que vale e para. */
    private String limiteAoIniciar(Path arquivo, String... mais) {
        List<String> opcoes = new ArrayList<>(List.of("--porteiro.politicas=" + arquivo, "--server.port=0", "--spring.datasource.url=" + endereco));
        opcoes.addAll(List.of(mais));
        try (ConfigurableApplicationContext central = SpringApplication.run(AppApplication.class, opcoes.toArray(String[]::new))) {
            Regras regras = central.getBean(RegrasService.class).agora();
            return regras.equipes().get("gerencia").reembolsarPedido().valorDireto().toPlainString();
        }
    }

    /** Uma mudança como a que a tela faz. */
    private void mudaPelaTela(String limite) {
        String atual = banco.sql("select conteudo from versoes_das_regras order by numero desc limit 1").query(String.class).single();
        String novo = atual.replaceFirst("\"valor_direto\":\"[^\"]*\"", "\"valor_direto\":\"" + limite + "\"");
        banco.sql("insert into versoes_das_regras (resumo, conteudo, origem, proposta_id, proposta_por, aprovada_por, motivo, mudancas, desde) "
                + "values ('daTela', :c, 'tela', gen_random_uuid(), 'bruno', 'elisa', 'x', '[]', now())").param("c", novo).update();
    }

    private UUID propostaAberta() {
        UUID id = UUID.randomUUID();
        banco.sql("insert into propostas_de_regras (id, partida, conteudo, mudancas, motivo, pessoa, equipe, situacao, criada_em) "
                + "select :id, numero, conteudo, '[]', 'x', 'bruno', 'gerencia', 'aguardando', now() from versoes_das_regras order by numero desc limit 1")
                .param("id", id).update();
        return id;
    }

    private int versoes() {
        return banco.sql("select count(*) from versoes_das_regras").query(Integer.class).single();
    }

    @Test
    void oArquivoValeNaPrimeiraVezEDepoisSoSeMudar() throws Exception {
        Path loja = arquivo("# As regras", "# As regras");
        assertThat(limiteAoIniciar(loja)).isEqualTo("200.00");
        mudaPelaTela("300.00");
        assertThat(limiteAoIniciar(loja)).as("reiniciar mantém o que foi mudado pela tela").isEqualTo("300.00");
        assertThat(limiteAoIniciar(arquivo("# As regras da empresa.", "# Outro comentário.\n\n#"))).as("comentário não conta").isEqualTo("300.00");
        assertThat(limiteAoIniciar(arquivo("[gerencia, direcao, seguranca]", "[seguranca, gerencia, direcao]"))).as("ordem não conta").isEqualTo("300.00");
        assertThat(versoes()).isEqualTo(2);

        UUID aberta = propostaAberta();
        Path outro = arquivo("valor_direto: 200.00", "valor_direto: 100.00");
        assertThat(limiteAoIniciar(outro)).isEqualTo("100.00");
        assertThat(versoes()).isEqualTo(3);
        assertThat(banco.sql("select situacao from propostas_de_regras where id = :id").param("id", aberta).query(String.class).single()).isEqualTo("cancelada");
        assertThat(banco.sql("select evento || ' ' || motivo from historico where evento like 'regras%' order by id").query(String.class).list()).containsExactly(
                "regras_mudadas Pelo arquivo: As primeiras regras vieram do arquivo",
                "regras_canceladas O arquivo de regras passou na frente",
                "regras_mudadas Pelo arquivo: O arquivo de regras mudou");
        assertThat(banco.sql("select mudancas::text from versoes_das_regras order by numero desc limit 1").query(String.class).single())
                .contains("equipes.gerencia.reembolsar_pedido.valor_direto", "300.00", "100.00", "restringe");

        assertThat(limiteAoIniciar(outro)).isEqualTo("100.00");
        assertThat(limiteAoIniciar(arquivo("# As regras", "# As regras"))).as("voltar ao que era também é mudar").isEqualTo("200.00");
        assertThat(versoes()).isEqualTo(4);
    }

    /** O arquivo foi mudado para o que a tela já tinha feito. Se isso não ficasse anotado, desfazer a mudança nele não valeria. */
    @Test
    void oArquivoQueAlcancaATelaTambemContaComoLido() throws Exception {
        limiteAoIniciar(arquivo("# As regras", "# As regras"));
        mudaPelaTela("300.00");
        assertThat(limiteAoIniciar(arquivo("valor_direto: 200.00", "valor_direto: 300.00"))).isEqualTo("300.00");
        assertThat(limiteAoIniciar(arquivo("# As regras", "# As regras"))).isEqualTo("200.00");
    }

    @Test
    void aSaidaDeEmergenciaTrazOArquivoDeVolta() throws Exception {
        Path loja = arquivo("# As regras", "# As regras");
        limiteAoIniciar(loja);
        assertThat(limiteAoIniciar(loja, "--porteiro.regras-do-arquivo=sim")).isEqualTo("200.00");
        assertThat(versoes()).as("já era igual: nada acontece").isEqualTo(1);
        mudaPelaTela("999.00");
        assertThat(limiteAoIniciar(loja, "--porteiro.regras-do-arquivo=nao")).isEqualTo("999.00");
        assertThat(limiteAoIniciar(loja, "--porteiro.regras-do-arquivo=sim")).isEqualTo("200.00");
        assertThat(limiteAoIniciar(loja)).isEqualTo("200.00");
        assertThat(banco.sql("select motivo from historico order by id desc limit 1").query(String.class).single()).contains("Pelo arquivo", "REGRAS_DO_ARQUIVO=sim");
    }

    @Test
    void arquivoInvalidoNaoIniciaNemComRegrasBoasNoBanco() throws Exception {
        limiteAoIniciar(arquivo("# As regras", "# As regras"));
        Path errado = arquivo("valor_direto: 200.00", "valor_direto: -1");
        assertThatThrownBy(() -> limiteAoIniciar(errado)).hasStackTraceContaining("campo equipes.gerencia.reembolsar_pedido.valor_direto: não pode ser negativo");
        assertThat(versoes()).isEqualTo(1);
    }

    @Test
    void seOQueHaNoBancoNaoServeMaisValeOArquivo() throws Exception {
        Path loja = arquivo("# As regras", "# As regras");
        limiteAoIniciar(loja);
        banco.sql("insert into versoes_das_regras (resumo, conteudo, origem, proposta_id, proposta_por, aprovada_por, motivo, mudancas, desde) "
                + "values ('x', '{\"campo_de_outra_versao\":1}', 'tela', gen_random_uuid(), 'bruno', 'elisa', 'x', '[]', now())").update();
        assertThat(limiteAoIniciar(loja)).isEqualTo("200.00");
        assertThat(versoes()).isEqualTo(3);
    }
}
