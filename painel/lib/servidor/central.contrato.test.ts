// @vitest-environment node
import { execFileSync } from "node:child_process";
import { beforeAll, expect, test, vi } from "vitest";
import type { LinhaDoHistorico } from "@/lib/historico";
import type { Solicitacao } from "@/lib/aprovacoes";
import type { Bloqueio } from "@/lib/bloqueios";
import type { Gasto } from "@/lib/gastos";
import { aplica, mudancasEntre, rascunhoDe, semEquipe } from "@/lib/rascunho";
import type { Proposta, RegrasDaTela, Versao } from "@/lib/regras";
import { regrasDaLoja } from "@/testes/regras";
import { bloqueia, desbloqueia, lerBloqueios, lerCaminho, lerEu, lerGastoDeHoje, lerGastos, lerHistorico, lerRegras, lerSolicitacoes, lerVersoes, propoeRegras, resolveProposta, resolveSolicitacao, sugereAlvos, sugerePessoas, sugereQuemGastou } from "./central";
import { propoe } from "./propostas";
import { abre } from "./sessoes";

const navegador = vi.hoisted(() => ({ cookie: "" }));
vi.mock("next/headers", () => ({ cookies: async () => ({ get: () => ({ value: navegador.cookie }) }) }));

const roteiro = (nome: string, ...resto: string[]) => execFileSync(`../roteiros/${nome}.sh`, resto, { encoding: "utf8" }).trim();
const entra = (pessoa: string) => {
  navegador.cookie = abre({ acesso: roteiro("_cracha", pessoa, "painel"), renova: "", venceEm: Date.now() + 300_000 });
};
const historico = async (pergunta: Record<string, string>) => {
  const lido = await lerHistorico(new URLSearchParams(pergunta));
  if (lido.tipo !== "ok") throw new Error(`a central respondeu ${lido.tipo}`);
  return lido.dados;
};

beforeAll(() => {
  const pedido = JSON.stringify({ pedido: "120", valor: "300.00", motivo: "Vidro partido", id: crypto.randomUUID() });
  roteiro("_chama", "marta", "reembolsar_pedido", pedido);
  roteiro("_chama", "ana", "consultar_pedido", '{"pedido":"120"}');
  entra("carla");
}, 30_000);

test("diz quem é a pessoa e que telas ela tem", async () => {
  expect(await lerEu()).toEqual({ tipo: "ok", dados: { pessoa: "carla", nome: "Carla Pinto", equipe: "auditoria", telas: ["gastos", "historico"], aviso: null } });
});

test("a linha do histórico traz cada campo que a tela mostra", async () => {
  const pagina = await historico({ dias: "7", pessoa: "marta", evento: "aguardando", ferramenta: "reembolsar_pedido", ia: "claude-code" });

  const linha = pagina.linhas[0];
  expect(linha).toEqual({
    id: expect.any(Number), chamada: expect.stringMatching(/^[\da-f-]{36}$/), solicitacao: expect.stringMatching(/^[\da-f-]{36}$/),
    quando: expect.any(String), pessoa: "marta", nome: "Marta Sá", equipe: "gerencia", ia: "claude-code", ferramenta: "reembolsar_pedido",
    parametros: { pedido: "120", valor: "300.00", motivo: "Vidro partido", id: expect.any(String) }, evento: "aguardando",
    motivo: expect.stringContaining("Passa de 200,00 €"), versaoRegras: expect.any(String), quantidade: 1, resultadoDesconhecido: false, mudancas: [],
  } satisfies Record<keyof LinhaDoHistorico, unknown>);
  expect(Number.isNaN(Date.parse(linha.quando))).toBe(false);
  expect(pagina).toMatchObject({ maisNovas: false, maisAntigas: expect.any(Boolean), ias: ["assistente", "claude-code", "codex"], fuso: "Europe/Lisbon" });
  expect(pagina.ferramentas).toEqual(expect.arrayContaining(["consultar_pedido", "reembolsar_pedido"]));
});

test("o caminho junta as etapas da mesma chamada", async () => {
  const { linhas } = await historico({ dias: "7", pessoa: "ana", evento: "concluido" });

  const caminho = await lerCaminho(linhas[0].id);

  expect(caminho).toMatchObject({ tipo: "ok", dados: [{ evento: "permitido" }, { evento: "concluido" }] });
});

test("as páginas andam para os dois lados", async () => {
  const { linhas } = await historico({ dias: "7" });

  expect((await historico({ dias: "7", antes: String(linhas[0].id) })).linhas[0].id).toBe(linhas[1].id);
  expect((await historico({ dias: "7", depois: String(linhas[1].id) })).linhas.map((l) => l.id)).toContain(linhas[0].id);
});

test("sugere pessoas pelo começo do nome", async () => {
  expect(await sugerePessoas("mar")).toEqual({ tipo: "ok", dados: [{ pessoa: "marta", nome: "Marta Sá", equipe: "gerencia" }] });
});

test("quem não é da auditoria recebe sem permissão", async () => {
  entra("elisa");

  expect((await lerHistorico(new URLSearchParams({ dias: "7" }))).tipo).toBe("sem-permissao");
});

test("os gastos trazem cada campo que a tela mostra", async () => {
  roteiro("_conversa", "marta", "olá");
  entra("carla");
  const numero = expect.any(Number);

  const lido = await lerGastos(new URLSearchParams({ dias: "1", pessoa: "marta" }));
  expect(lido).toEqual({ tipo: "ok", dados: { linhas: [expect.anything()], mais: false, teto: 100000, hoje: { tokens: numero, pessoas: numero }, fuso: "Europe/Lisbon" } });
  expect(lido.tipo === "ok" && lido.dados.linhas[0]).toEqual({
    dia: expect.stringMatching(/^\d{4}-\d\d-\d\d$/), pessoa: "marta", nome: "Marta Sá", equipe: "gerencia", chamadas: numero, tokens: numero, estimado: false,
  } satisfies Record<keyof Gasto, unknown>);
  expect(await sugereQuemGastou("mar")).toEqual({ tipo: "ok", dados: [{ pessoa: "marta", nome: "Marta Sá", equipe: "gerencia" }] });
  expect((await lerGastoDeHoje()).tipo).toBe("sem-permissao");

  entra("marta");
  expect(await lerGastoDeHoje()).toEqual({ tipo: "ok", dados: { tokens: numero, teto: 100000, estimado: false, voltaEm: expect.any(String) } });
}, 30_000);

test("a solicitação traz cada campo que a tela mostra, e aprovar e negar respondem", async () => {
  const pede = (pedido: string) =>
    JSON.parse(JSON.parse(roteiro("_chama", "marta", "reembolsar_pedido", JSON.stringify({ pedido, valor: "201.00", motivo: "Tampa riscada", id: crypto.randomUUID() }))).content[0].text).solicitacao as string;
  const [uma, outra] = [pede("150"), pede("151")];
  entra("elisa");

  const lido = await lerSolicitacoes(1);
  if (lido.tipo !== "ok") throw new Error(`a central respondeu ${lido.tipo}`);
  expect(lido.dados).toMatchObject({ mais: false, aguardando: expect.any(Number), total: expect.stringMatching(/^\d+\.\d\d$/), agora: expect.any(String), fuso: "Europe/Lisbon" });
  expect(lido.dados.solicitacoes.find((s) => s.id === uma)).toEqual({
    id: uma, pedido: 150, valorDoPedido: "2400.00", valor: "201.00", textoDaIa: "Tampa riscada", porque: "Passa de 200,00 € no pedido", pessoa: "marta",
    nome: "Marta Sá", ia: "claude-code", situacao: "aguardando", criadaEm: expect.any(String), venceEm: expect.any(String), encerradaEm: null,
    resolvidaPor: null, nomeDeQuemResolveu: null,
  } satisfies Record<keyof Solicitacao, unknown>);

  expect(await resolveSolicitacao(uma, "aprovar")).toEqual({ tipo: "ok", dados: { situacao: "concluida", mensagem: "Reembolso de 201,00 € do pedido 150 feito." } });
  expect(await resolveSolicitacao(uma, "aprovar")).toEqual({ tipo: "recusado", codigo: 409, detalhe: expect.stringContaining("já foi concluída") });
  expect(await resolveSolicitacao(outra, "negar", "Pedido trocado")).toMatchObject({ tipo: "ok", dados: { situacao: "negada" } });

  const depois = await lerSolicitacoes(1);
  expect(depois.tipo === "ok" && depois.dados.solicitacoes.find((s) => s.id === uma)).toMatchObject({
    situacao: "concluida", encerradaEm: expect.any(String), resolvidaPor: "elisa", nomeDeQuemResolveu: "Elisa Duarte",
  });
});

test("o bloqueio traz cada campo que a tela mostra, e bloquear e desbloquear respondem", async () => {
  roteiro("_chama", "rui", "consultar_pedido", '{"pedido":"120"}');
  roteiro("_solta");
  entra("diego");

  expect(await sugereAlvos("pessoa", "rui")).toEqual({ tipo: "ok", dados: [{ alvo: "rui", nome: "Rui Teles", equipe: "gerencia" }] });
  expect(await sugereAlvos("ia", "Claude Code")).toEqual({ tipo: "ok", dados: [{ alvo: "claude-code", nome: "claude-code", equipe: null }] });
  const pedido = { tipo: "pessoa", alvo: "rui", motivo: "Suspeita" };
  const feito = await bloqueia(pedido);
  if (feito.tipo !== "ok") throw new Error(`a central respondeu ${feito.tipo}`);
  expect(feito.dados.mensagem).toMatch(/^Bloqueio de Rui Teles feito\./);
  expect(await bloqueia(pedido)).toEqual({ tipo: "recusado", codigo: 409, detalhe: expect.stringContaining("já existe") });
  expect(await bloqueia({ ...pedido, motivo: " " })).toMatchObject({ tipo: "recusado", codigo: 400 });

  const lido = await lerBloqueios(1);
  if (lido.tipo !== "ok") throw new Error(`a central respondeu ${lido.tipo}`);
  expect(lido.dados).toMatchObject({ mais: false, quantos: expect.any(Number), agora: expect.any(String), fuso: "Europe/Lisbon" });
  expect(lido.dados.bloqueios.find((b) => b.id === feito.dados.id)).toEqual({
    id: feito.dados.id, tipo: "pessoa", alvo: "rui", nome: "Rui Teles", equipe: "gerencia", motivo: "Suspeita", quemBloqueou: "Diego Nunes", quando: expect.any(String),
  } satisfies Record<keyof Bloqueio, unknown>);

  expect(await desbloqueia(feito.dados.id, "Fim")).toMatchObject({ tipo: "ok", dados: { mensagem: expect.stringContaining("Desbloqueio feito") } });
  expect(await desbloqueia(feito.dados.id, "Fim")).toMatchObject({ tipo: "recusado", codigo: 409 });
});

const regrasDeAgora = async () => {
  const lido = await lerRegras();
  if (lido.tipo !== "ok") throw new Error(`a central respondeu ${lido.tipo}`);
  return lido.dados;
};

test("as regras e a proposta trazem cada campo que a tela mostra, e a lista do painel é igual à da central", async () => {
  entra("bruno");
  const antes = await regrasDeAgora();
  expect(antes).toEqual({
    versao: expect.anything(), regras: expect.anything(), soPeloArquivo: ["fuso", "telas.regras", "aprovadores_das_regras"], proposta: null,
    pode: { propor: true, aprovar: false, negar: false, retirar: false }, fuso: "Europe/Lisbon",
  } satisfies Record<keyof RegrasDaTela, unknown>);
  expect(Object.keys(antes.regras).sort()).toEqual(Object.keys(regrasDaLoja).sort());
  expect(antes.versao).toEqual({
    numero: expect.any(Number), resumo: expect.any(String), origem: "arquivo", propostaPor: null, aprovadaPor: null, motivo: expect.any(String), mudancas: [], desde: expect.any(String),
  } satisfies Record<keyof Versao, unknown>);

  // Um pouco de cada tipo de mudança, escrito como a pessoa escreveria.
  const rascunho = semEquipe(rascunhoDe(antes.regras), "suporte");
  rascunho.limites = { ...rascunho.limites, reembolso_direto_por_dia: "1.500", chamadas_por_minuto: "90", "gastos.tokens_por_pessoa_por_dia": "90.000" };
  rascunho.telas = { ...rascunho.telas, aprovacoes: ["seguranca", "direcao"], historico: [] };
  const { gerencia, direcao } = rascunho.equipes;
  rascunho.equipes = {
    ...rascunho.equipes, "Zelo.a": { reembolsar_pedido: { ias: ["cursor"], valor_direto: "0", valor_com_aprovacao: "10,5", aprovadores: "seguranca" } }, direcao: { ...direcao, ver_solicitacao: { ias: ["codex"] } },
    gerencia: { consultar_pedido: { ias: ["cursor", "codex"] }, reembolsar_pedido: { ...gerencia.reembolsar_pedido!, valor_direto: "300", valor_com_aprovacao: "900,00", aprovadores: "seguranca" } },
  };
  const novas = aplica(rascunho, antes.regras);
  const feita = await propoeRegras({ partida: antes.versao.numero, regras: JSON.stringify(novas), motivo: "Natal" });
  if (feita.tipo !== "ok") throw new Error(JSON.stringify(feita));
  expect(feita.dados).toEqual({ id: expect.any(String), situacao: "aguardando", mensagem: expect.stringContaining("Outra pessoa precisa aprovar"), mudancas: mudancasEntre(antes.regras, novas) });

  expect(await propoeRegras({ partida: antes.versao.numero, regras: JSON.stringify(novas), motivo: "x" })).toEqual({ tipo: "recusado", codigo: 409, detalhe: expect.stringContaining("Bruno Sá") });
  expect(await resolveProposta(feita.dados.id, "aprovar")).toMatchObject({ tipo: "sem-permissao", detalhe: "Ninguém aprova nem nega a própria proposta." });
  expect((await regrasDeAgora()).pode).toEqual({ propor: false, aprovar: false, negar: false, retirar: true });

  entra("elisa");
  const aberta = await regrasDeAgora();
  expect(aberta.pode).toEqual({ propor: false, aprovar: true, negar: true, retirar: false });
  expect(aberta.proposta).toEqual({
    id: feita.dados.id, pessoa: "bruno", nome: "Bruno Sá", equipe: "gerencia", motivo: "Natal", mudancas: feita.dados.mudancas, criadaEm: expect.any(String),
  } satisfies Record<keyof Proposta, unknown>);
  expect(await resolveProposta(feita.dados.id, "negar", "Fica como está")).toMatchObject({ tipo: "ok", dados: { situacao: "negada", mensagem: "Proposta negada. Nada mudou." } });
  expect(await resolveProposta(feita.dados.id, "aprovar")).toMatchObject({ tipo: "recusado", codigo: 409, detalhe: "Esta proposta já foi negada." });
  expect(await lerVersoes(1)).toMatchObject({ tipo: "ok", dados: { versoes: expect.arrayContaining([antes.versao]), mais: expect.any(Boolean), fuso: "Europe/Lisbon" } });
});

test.each([
  ["o limite direto maior que o de aprovação", "5000", "equipes.gerencia.reembolsar_pedido.valor_direto", "é maior que valor_com_aprovacao"],
  ["o que não é número", "muito", "equipes.gerencia.reembolsar_pedido.valor_direto", "valor ou formato errado"],
  ["o campo vazio", "", "equipes.gerencia.reembolsar_pedido.valor_direto", "falta este campo"],
])("a central diz qual campo está errado: %s", async (_, valor, campo, problema) => {
  entra("bruno");
  const { versao, regras } = await regrasDeAgora();
  const rascunho = structuredClone(rascunhoDe(regras));
  rascunho.equipes.gerencia.reembolsar_pedido!.valor_direto = valor;

  expect(await propoeRegras({ partida: versao.numero, regras: JSON.stringify(aplica(rascunho, regras)), motivo: "x" })).toMatchObject({ tipo: "recusado", codigo: 422, campo, problema });
});

test.each([
  ["campo repetido", '"200.00","valor_direto":"300.00"', 400],
  ["casas que um double perderia", "300.00000000000000001", 422],
])("pelo painel, a central recusa nas regras: %s", async (_, valor, codigo) => {
  entra("bruno");
  const { versao, regras } = await regrasDeAgora();
  const escritas = JSON.stringify(regras).replace(/("valor_direto":)"[^"]*"/, `$1${valor}`);

  expect(await propoe({ partida: String(versao.numero), regras: escritas, motivo: "x" })).toMatchObject({ tipo: "recusado", codigo });
  expect((await regrasDeAgora()).proposta).toBeNull();
});
