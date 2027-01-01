import { expect, test } from "vitest";
import { aplica, comoTexto, mudancasEntre, rascunhoDe, semEquipe } from "./rascunho";
import { emPalavras, frasesDaEquipe, problemaEscrito, type ConteudoDasRegras } from "./regras";
import { regrasDaLoja } from "@/testes/regras";

const muda = (faz: (r: ConteudoDasRegras) => void) => {
  const nova = structuredClone(regrasDaLoja);
  faz(nova);
  return mudancasEntre(regrasDaLoja, nova);
};

test.each([
  ["200,00", "200.00"], ["200", "200.00"], ["300,5", "300.50"], ["300.50", "300.50"], ["1.000,00", "1000.00"], ["1.000", "1000.00"], [" 300 € ", "300.00"],
  ["1.000.000", "1000000.00"], ["060", "60.00"], ["-5", "-5"], ["abc", "abc"], ["", ""], ["1e999999999", "1e999999999"], ["1,234", "1.234"], ["1,000", "1,000"], ["10,0", "10.00"], ["10,5000", "10,5000"], ["1,2,3", "1,2,3"],
])("o dinheiro escrito %s é lido como %s", (escrito, lido) => {
  expect(comoTexto(escrito, true)).toBe(lido);
});

test.each([["100.000", "100000"], ["60", "60"], ["060", "60"], ["60.9", "60.9"], ["60,9", "60.9"], ["1 000", "1000"], ["muitas", "muitas"]])(
  "o número escrito %s é lido como %s", (escrito, lido) => {
    expect(comoTexto(escrito, false)).toBe(lido);
  },
);

test("abrir para mudar e não mexer em nada não muda nada", () => {
  expect(mudancasEntre(regrasDaLoja, aplica(rascunhoDe(regrasDaLoja), regrasDaLoja))).toEqual([]);
});

test("a lista do que muda diz o campo, o antes, o depois e o sentido", () => {
  expect(muda((r) => {
    r.prazo_da_solicitacao_minutos = "20";
    r.equipes.gerencia.reembolsar_pedido!.valor_direto = "300.00";
    r.equipes.suporte.consultar_pedido!.ias = ["assistente", "claude-code", "cursor"];
    r.telas.historico = [];
    r.equipes.gerencia.reembolsar_pedido!.aprovadores = "seguranca";
  })).toEqual([
    { campo: "prazo_da_solicitacao_minutos", de: "30", para: "20", sentido: "restringe" },
    { campo: "telas.historico", de: "auditoria", para: null, sentido: "restringe" },
    { campo: "equipes.gerencia.reembolsar_pedido.valor_direto", de: "200.00", para: "300.00", sentido: "libera mais" },
    { campo: "equipes.gerencia.reembolsar_pedido.aprovadores", de: "direcao", para: "seguranca", sentido: "muda" },
    { campo: "equipes.suporte.consultar_pedido.ias", de: null, para: "cursor", sentido: "libera mais" },
    { campo: "equipes.suporte.consultar_pedido.ias", de: "codex", para: null, sentido: "restringe" },
  ]);
});

test.each([
  ["abc", "muda"], ["30.0", "muda"], ["29", "restringe"], ["31", "libera mais"],
])("o prazo de 30 trocado por %s: %s", (para, sentido) => {
  expect(muda((r) => { r.prazo_da_solicitacao_minutos = para; })).toEqual([{ campo: "prazo_da_solicitacao_minutos", de: "30", para, sentido }]);
});

test("criar e apagar equipe entram na lista, com as ações dela", () => {
  const lista = muda((r) => {
    r.equipes.estoque = { ver_solicitacao: { ias: ["codex"] } };
    delete r.equipes.suporte;
  });
  expect(lista).toEqual([
    { campo: "equipes.estoque", de: null, para: "criada", sentido: "muda" },
    { campo: "equipes.estoque.ver_solicitacao", de: null, para: "permitido", sentido: "libera mais" },
    { campo: "equipes.estoque.ver_solicitacao.ias", de: null, para: "codex", sentido: "libera mais" },
    { campo: "equipes.suporte", de: "existia", para: null, sentido: "muda" },
    { campo: "equipes.suporte.consultar_pedido", de: "permitido", para: null, sentido: "restringe" },
    { campo: "equipes.suporte.consultar_pedido.ias", de: "assistente", para: null, sentido: "restringe" },
    { campo: "equipes.suporte.consultar_pedido.ias", de: "claude-code", para: null, sentido: "restringe" },
    { campo: "equipes.suporte.consultar_pedido.ias", de: "codex", para: null, sentido: "restringe" },
  ]);
});

test("apagar uma equipe a tira também das telas", () => {
  const sem = aplica(semEquipe(rascunhoDe(regrasDaLoja), "suporte"), regrasDaLoja);
  expect(sem.telas.assistente).toEqual(["gerencia"]);
  expect(Object.keys(sem.equipes)).not.toContain("suporte");
});

test("os três campos que só mudam pelo arquivo vão como estavam", () => {
  const rascunho = structuredClone(rascunhoDe(regrasDaLoja));
  rascunho.telas.regras = ["suporte"];
  expect(aplica(rascunho, regrasDaLoja)).toMatchObject({ fuso: "Europe/Lisbon", aprovadores_das_regras: ["direcao", "seguranca"], telas: { regras: ["direcao", "gerencia", "seguranca"] } });
});

const uma = (campo: string, de: string | null, para: string | null, sentido = "muda") => Object.values(emPalavras({ campo, de, para, sentido }));

test.each([
  [uma("prazo_da_solicitacao_minutos", "30", "1440"), ["Prazo da solicitação", "30 minutos", "1.440 minutos"]],
  [uma("prazo_da_solicitacao_minutos", "1", "2"), ["Prazo da solicitação", "1 minuto", "2 minutos"]],
  [uma("chamadas_por_minuto", "1", "60"), ["Chamadas por minuto, por pessoa e por IA", "1", "60"]],
  [uma("gastos.tokens_por_pessoa_por_dia", "100000", "0"), ["Tokens do modelo por pessoa por dia", "100.000", "0"]],
  [uma("telas.bloqueios", null, "seguranca"), ["Quem abre a tela Bloqueios", "", "entra segurança"]],
  [uma("equipes.gerencia.reembolsar_pedido.valor_direto", "200.00", "1300.00"), ["Equipe gerência: reembolso direto por pedido", "200,00 €", "1.300,00 €"]],
  [uma("equipes.gerencia.reembolsar_pedido.valor_direto", "200.00", null), ["Equipe gerência: reembolso direto por pedido", "200,00 €", "deixa de existir"]],
  [uma("equipes.gerencia.reembolsar_pedido.aprovadores", "direcao", "seguranca"), ["Equipe gerência: quem aprova os reembolsos", "direção", "segurança"]],
  [uma("equipes.suporte.consultar_pedido.ias", "claude-code", null), ["Equipe suporte: IAs para consultar pedidos", "", "sai Claude Code"]],
  [uma("equipes.suporte.ver_solicitacao", null, "permitido"), ["Equipe suporte: ver as próprias solicitações", "não podia", "pode"]],
  [uma("equipes.suporte.consultar_pedido", "permitido", null), ["Equipe suporte: consultar pedidos", "podia", "deixa de poder"]],
  [uma("equipes.suporte", "existia", null), ["Equipe suporte", "existia", "apagada"]],
  // Um ponto no nome não pode fazer uma coisa passar por outra diante de quem aprova.
  [uma("equipes.suporte.consultar_pedido", null, "criada"), ["Equipe suporte.consultar_pedido", "não existia", "criada"]],
  [uma("equipes.a.b.consultar_pedido.ias", null, "codex"), ["Equipe a.b: IAs para consultar pedidos", "", "entra Codex"]],
  [uma("fuso", "Europe/Lisbon", "Asia/Tokyo"), ["Fuso horário", "Europe/Lisbon", "Asia/Tokyo"]],
  [uma("toString", "a", "b"), ["toString", "a", "b"]],
])("a mudança aparece em palavras: %j", (escrita, esperado) => {
  expect(escrita).toEqual(esperado);
});

test("cada equipe se descreve em frases curtas", () => {
  expect(frasesDaEquipe(regrasDaLoja.equipes.gerencia)).toEqual([
    "Consulta pedidos com Assistente, Claude Code e Codex.",
    "Reembolsa até 200,00 € direto e até 1.000,00 € com aprovação da direção, com Assistente e Claude Code.",
    "Vê as próprias solicitações com Assistente e Claude Code.",
  ]);
  expect(frasesDaEquipe({})).toEqual(["Não faz nada pelas IAs."]);
});

test("o problema que a central achou não mostra nome de campo do arquivo", () => {
  expect(problemaEscrito("é maior que valor_com_aprovacao")).toBe("É maior que o valor com aprovação");
});
