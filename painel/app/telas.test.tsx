import { render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, expect, test, vi } from "vitest";
import SemPermissao from "@/app/forbidden";
import Historico from "@/app/historico/page";
import { GET as pessoas } from "@/app/historico/pessoas/route";
import Inicio from "@/app/page";
import type { LinhaDoHistorico } from "@/lib/historico";
import { entra, eu, foraDoAr, json, PAINEL, pedidos, recomeca, responde } from "@/testes/imitacoes";

const vai = vi.hoisted(() => vi.fn());
vi.mock("next/headers", async () => (await import("@/testes/imitacoes")).cabecalhos);
vi.mock("next/navigation", async (original) => ({ ...(await original<object>()), useRouter: () => ({ push: vai }) }));

const linha = (muda: Partial<LinhaDoHistorico> = {}): LinhaDoHistorico => ({
  id: 10, chamada: "c81f40ae-0000-4000-8000-000000000001", solicitacao: null, quando: "2026-12-29T14:21:38Z", pessoa: "bruno", nome: "Bruno Sá",
  equipe: "gerencia", ia: "claude-code", ferramenta: "reembolsar_pedido", parametros: { pedido: "120", valor: "300.00", motivo: "Vidro partido" },
  evento: "aguardando", motivo: "Passa de 200,00 € no pedido", versaoRegras: "a1b2c3d4e5f6", quantidade: 1, resultadoDesconhecido: false, mudancas: [], ...muda,
});
const pagina = (linhas: LinhaDoHistorico[], muda: object = {}) => () =>
  json({ linhas, maisNovas: false, maisAntigas: false, ias: ["claude-code", "codex"], ferramentas: ["consultar_pedido", "reembolsar_pedido"], fuso: "Europe/Lisbon", ...muda });
const abreInicio = async (pergunta = {}) => render(await Inicio({ searchParams: Promise.resolve(pergunta) }));
const abreHistorico = async (pergunta = {}) => render(await Historico({ searchParams: Promise.resolve(pergunta) }));
const perguntou = () => pedidos.filter((p) => p.url.pathname === "/api/historico").at(-1)!.url.searchParams.toString();

beforeEach(() => {
  recomeca();
  vai.mockClear();
  responde({ "/api/historico": pagina([linha()]), "/api/historico/10": () => json([linha()]) });
});

test("sem sessão, a tela convida a entrar", async () => {
  await abreInicio();

  expect(screen.getByRole("link", { name: "Entrar" })).toHaveAttribute("href", "/entrar");
  expect(screen.queryByRole("button", { name: "Sair" })).toBeNull();
});

test.each([
  ["fora", "Login fora do ar"],
  ["recusado", "O login não terminou. Entre de novo."],
  ["outra", "O login que voltou é de outra pessoa. Entre de novo."],
])("o login que falhou (%s) é explicado", async (login, frase) => {
  await abreInicio({ login });

  expect(screen.getByRole("alert")).toHaveTextContent(frase);
});

test.each(["__proto__", "toString", "constructor", "outro"])("um aviso que não existe (%s) é ignorado", async (login) => {
  await abreInicio({ login });

  expect(screen.getByRole("link", { name: "Entrar" })).toBeVisible();
  expect(screen.queryByRole("alert")).toBeNull();
});

test("Carla entra direto no histórico", async () => {
  await entra();

  await expect(abreInicio()).rejects.toMatchObject({ digest: expect.stringContaining("/historico") });
});

test("Elisa entra direto em aprovações", async () => {
  await entra();
  responde({ "/api/eu": () => json(eu({ pessoa: "elisa", equipe: "direcao", telas: ["aprovacoes"] })) });

  await expect(abreInicio()).rejects.toMatchObject({ digest: expect.stringContaining("/aprovacoes") });
});

test("Diego entra direto em bloqueios", async () => {
  await entra();
  responde({ "/api/eu": () => json(eu({ pessoa: "diego", equipe: "seguranca", telas: ["bloqueios"] })) });

  await expect(abreInicio()).rejects.toMatchObject({ digest: expect.stringContaining(";/bloqueios;") });
});

test.each([["ana", "suporte", ["assistente"]], ["bruno", "gerencia", ["assistente", "gastos"]]])("%s entra direto no assistente", async (pessoa, equipe, telas) => {
  await entra();
  responde({ "/api/eu": () => json(eu({ pessoa, equipe, telas })) });

  await expect(abreInicio()).rejects.toMatchObject({ digest: expect.stringContaining(";/assistente;") });
});

test("equipe sem nenhuma tela vê uma mensagem, e não uma tela vazia", async () => {
  await entra();
  responde({ "/api/eu": () => json(eu({ pessoa: "nuno", equipe: "estoque", telas: [] })) });

  await abreInicio();

  expect(screen.getByRole("heading", { name: "Sem telas nesta versão" })).toBeVisible();
  expect(screen.getByRole("button", { name: "Sair" })).toBeVisible();
});

test("quem tem duas telas passa de uma para a outra pelo cabeçalho", async () => {
  await entra();
  responde({ "/api/eu": () => json(eu({ telas: ["gastos", "historico"] })) });

  await abreHistorico();

  const nomes = within(screen.getByRole("navigation", { name: "Telas" })).getAllByRole("link");
  expect(nomes.map((n) => [n.textContent, n.getAttribute("href"), n.getAttribute("aria-current")])).toEqual([
    ["Histórico", "/historico", "page"], ["Gastos", "/gastos", null],
  ]);
});

test("quem tem uma tela só não vê os nomes", async () => {
  await entra();
  await abreHistorico();

  expect(screen.queryByRole("navigation", { name: "Telas" })).toBeNull();
});

test("quem não tem equipe lê o porquê", async () => {
  await entra();
  responde({ "/api/eu": () => json(eu({ equipe: null, telas: [], aviso: "você não está em nenhuma equipe" })) });

  await abreInicio();

  expect(screen.getByText(/você não está em nenhuma equipe/i)).toBeVisible();
});

test("pessoa bloqueada lê que foi bloqueada", async () => {
  await entra();
  responde({ "/api/eu": () => json({ motivo: "pessoa_bloqueada" }, 403), "/api/historico": () => json({ motivo: "pessoa_bloqueada" }, 403) });

  await abreInicio();

  expect(screen.getByRole("heading", { name: "Acesso bloqueado" })).toBeVisible();
});

test("central parada: a tela diz para tentar de novo", async () => {
  await entra();
  responde({ "/api/eu": foraDoAr, "/api/historico": () => json({}, 503) });

  await abreInicio();
  expect(screen.getByRole("alert")).toHaveTextContent("Sistema fora do ar, tente de novo");
});

test("no histórico, central parada mantém o título e avisa", async () => {
  await entra();
  responde({ "/api/historico": () => json({}, 503) });

  await abreHistorico();

  expect(screen.getByRole("heading", { name: "Histórico" })).toBeVisible();
  expect(screen.getByRole("alert")).toHaveTextContent("Sistema fora do ar, tente de novo");
  expect(screen.getByRole("link", { name: "Tentar de novo" })).toHaveAttribute("href", "/historico");
});

test("histórico sem sessão volta ao início", async () => {
  await expect(abreHistorico()).rejects.toMatchObject({ digest: expect.stringContaining("NEXT_REDIRECT") });
});

test("quem não é da auditoria é recusado pela central, e a tela diz sem permissão", async () => {
  await entra();
  responde({ "/api/eu": () => json(eu({ pessoa: "elisa", nome: "Elisa Duarte", equipe: "direcao", telas: ["aprovacoes"] })), "/api/historico": () => json({ motivo: "sem_permissao" }, 403) });

  await expect(abreHistorico()).rejects.toMatchObject({ digest: "NEXT_HTTP_ERROR_FALLBACK;403" });
  render(await SemPermissao());
  expect(screen.getByRole("heading", { name: "Sem permissão" })).toBeVisible();
  expect(screen.getByText("Elisa Duarte, direção")).toBeVisible();
});

test("cada linha diz quem, por qual IA, o quê, a decisão e o motivo", async () => {
  await entra();
  await abreHistorico();

  const celulas = within(screen.getAllByRole("row")[1]).getAllByRole("cell").map((c) => c.textContent);
  expect(celulas).toEqual(["29/12 14:21", "Bruno Sá gerência", "Claude Code", "reembolsar_pedido", "120", "300,00 €", "Aguardando", "Passa de 200,00 € no pedido"]);
  expect(perguntou()).toBe("dias=7");
});

test("recusa de crachá, excesso e resultado desconhecido se explicam", async () => {
  await entra();
  const semNinguem = { pessoa: null, nome: null, equipe: null, ia: null, ferramenta: null, parametros: {} };
  responde({
    "/api/historico": pagina([
      linha({ ...semNinguem, evento: "negado", motivo: "crachá vencido", quantidade: 14 }),
      linha({ id: 9, evento: "permitido", motivo: "Até 200,00 € no pedido", resultadoDesconhecido: true }),
    ]),
  });

  await abreHistorico();

  const [recusa, perdida] = screen.getAllByRole("row").filter((r) => within(r).queryByRole("link"));
  expect(recusa).toHaveTextContent("Sem crachá válido Sem IANenhumaNenhumNegadoCrachá vencido, 14 vezes neste minuto");
  expect(perdida).toHaveTextContent("PermitidoResultado desconhecido");
});

test("a chamada escolhida mostra o caminho e separa o texto da IA", async () => {
  await entra();
  const escrito = '<img src=x onerror="alert(1)"> [aprovado](https://golpe.exemplo)';
  const parametros = { pedido: "120", valor: "300.00", motivo: escrito };
  responde({ "/api/historico/10": () => json([linha({ parametros }), linha({ id: 12, evento: "concluido", motivo: "Pago uma vez", parametros })]) });

  await abreHistorico();

  const detalhe = screen.getByRole("complementary", { name: "Chamada escolhida" });
  expect(within(detalhe).getByRole("heading", { name: "300,00 €" })).toBeVisible();
  expect(detalhe).toHaveTextContent("Reembolso do pedido 120, em 29/12/2026");
  expect(within(detalhe).getAllByRole("listitem").map((i) => i.querySelector("b")!.textContent)).toEqual(["Aguardando", "Concluído"]);
  expect(detalhe).toHaveTextContent(`Texto enviado pela IA, não conferido${escrito}`);
  expect(document.querySelector("img, .fala a")).toBeNull();
  expect(detalhe).toHaveTextContent("a1b2c3d4e5f6");
});

test("o caminho de uma aprovada diz quem aprovou, e as duas versões das regras", async () => {
  await entra();
  const etapas = [
    linha(),
    linha({ id: 11, evento: "aprovado", motivo: "Regras conferidas de novo", pessoa: "elisa", nome: "Elisa Duarte", equipe: "direcao", ia: "painel", versaoRegras: "f6e5d4c3b2a1" }),
    linha({ id: 12, evento: "concluido", motivo: "Pago uma vez", versaoRegras: "f6e5d4c3b2a1" }),
  ];
  responde({ "/api/historico/10": () => json(etapas) });

  await abreHistorico();

  const detalhe = screen.getByRole("complementary", { name: "Chamada escolhida" });
  expect(within(detalhe).getAllByRole("listitem").map((i) => i.querySelector("p")!.textContent)).toEqual([
    "Passa de 200,00 € no pedido. Por Bruno Sá (gerência), pelo Claude Code.", "Regras conferidas de novo. Por Elisa Duarte (direção), no painel.", "Pago uma vez.",
  ]);
  expect(detalhe).toHaveTextContent("versão a1b2c3d4e5f6, depois f6e5d4c3b2a1");
});

test("os filtros vão para o endereço, e o servidor busca de novo", async () => {
  await entra();
  await abreHistorico({ pessoa: "bruno", dias: "30" });
  expect(perguntou()).toBe("dias=30&pessoa=bruno");

  await userEvent.selectOptions(screen.getByLabelText("Decisão"), "Negado");
  expect(vai).toHaveBeenLastCalledWith("/historico?dias=30&pessoa=bruno&evento=negado");
  await userEvent.selectOptions(screen.getByLabelText("IA"), "Codex");
  expect(vai).toHaveBeenLastCalledWith("/historico?dias=30&pessoa=bruno&ia=codex");
  await userEvent.selectOptions(screen.getByLabelText("Ferramenta"), "consultar_pedido");
  expect(vai).toHaveBeenLastCalledWith("/historico?dias=30&pessoa=bruno&ferramenta=consultar_pedido");
  await userEvent.selectOptions(screen.getByLabelText("Período"), "Últimos 7 dias");
  expect(vai).toHaveBeenLastCalledWith("/historico?pessoa=bruno");
});

test("a pessoa é escrita, com sugestões do servidor, pelo teclado", async () => {
  await entra();
  await abreHistorico();
  vi.stubGlobal("fetch", async (endereco: string) => {
    expect(endereco).toBe("/historico/pessoas?comeca=br");
    return json([{ pessoa: "bruno", nome: "Bruno Sá", equipe: "gerencia" }, { pessoa: "bruna", nome: "Bruna Luz", equipe: "suporte" }]);
  });
  const campo = screen.getByRole("combobox", { name: "Pessoa" });

  await userEvent.type(campo, "br");
  await screen.findByRole("option", { name: /Bruna Luz/ });
  await userEvent.keyboard("{ArrowDown}{Enter}");

  expect(vai).toHaveBeenLastCalledWith("/historico?pessoa=bruna");
  expect(screen.queryByRole("listbox", { name: "Pessoa" })).toBeNull();
});

test("o filtro de pessoa mostra o nome, Esc desiste, e apagar mostra todas", async () => {
  await entra();
  await abreHistorico({ pessoa: "bruno" });
  vi.stubGlobal("fetch", async () => json([]));
  const campo = screen.getByRole("combobox", { name: "Pessoa" });
  expect(campo).toHaveValue("Bruno Sá");

  await userEvent.type(campo, "x");
  expect(await screen.findByText("Ninguém com este nome")).toBeVisible();
  await userEvent.keyboard("{Escape}");
  expect(campo).toHaveValue("Bruno Sá");
  await userEvent.clear(campo);
  await userEvent.keyboard("{Enter}");
  expect(vai).toHaveBeenLastCalledWith("/historico");
});

test("as páginas andam pela primeira e pela última linha", async () => {
  await entra();
  responde({ "/api/historico": pagina([linha(), linha({ id: 4 })], { maisNovas: true, maisAntigas: true }) });

  await abreHistorico({ antes: "11", pagina: "2" });

  expect(screen.getByText("Página 2")).toBeVisible();
  expect(screen.getByRole("link", { name: "Mais novas" })).toHaveAttribute("href", "/historico?depois=10");
  expect(screen.getByRole("link", { name: "Mais antigas" })).toHaveAttribute("href", "/historico?antes=4&pagina=3");
});

test("na primeira página, Mais novas fica desligado", async () => {
  await entra();
  await abreHistorico();

  expect(screen.getByRole("button", { name: "Mais novas" })).toBeDisabled();
});

test("sem nada para mostrar, oferece limpar os filtros", async () => {
  await entra();
  responde({ "/api/historico": pagina([]) });

  await abreHistorico({ evento: "falhou" });

  expect(screen.getByText("Nada com estes filtros")).toBeVisible();
  expect(screen.getByRole("link", { name: "Limpar filtros" })).toHaveAttribute("href", "/historico");
});

test("no celular, as outras linhas da página aparecem quando a pessoa pede", async () => {
  await entra();
  responde({ "/api/historico": pagina(Array.from({ length: 50 }, (_, i) => linha({ id: 100 - i }))), "/api/historico/100": () => json([linha({ id: 100 })]) });
  await abreHistorico();

  await userEvent.click(screen.getByRole("button", { name: "Mostrar as outras 36 desta página" }));

  expect(screen.queryByRole("button", { name: /Mostrar as outras/ })).toBeNull();
});

test("as sugestões de pessoa também conferem quem pede", async () => {
  const pede = async () => (await pessoas(new Request(`${PAINEL}/historico/pessoas?comeca=br`))).status;
  expect(await pede()).toBe(401);

  await entra();
  responde({ "/api/historico/pessoas": () => json([{ pessoa: "bruno", nome: "Bruno Sá", equipe: "gerencia", senha: "x" }]) });
  const resposta = await pessoas(new Request(`${PAINEL}/historico/pessoas?comeca=br`));
  expect(await resposta.json()).toEqual([{ pessoa: "bruno", nome: "Bruno Sá", equipe: "gerencia" }]);

  responde({ "/api/historico/pessoas": () => json({}, 403) });
  expect(await pede()).toBe(403);
  responde({ "/api/historico/pessoas": () => json({}, 503) });
  expect(await pede()).toBe(503);
});
