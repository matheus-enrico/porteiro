import { act, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { beforeEach, expect, test, vi } from "vitest";
import { GET as alvos } from "@/app/bloqueios/alvos/route";
import { POST as bloquear } from "@/app/bloqueios/bloquear/route";
import { POST as desbloquear } from "@/app/bloqueios/[id]/desbloquear/route";
import Bloqueios from "@/app/bloqueios/page";
import type { Bloqueio, PaginaDeBloqueios } from "@/lib/bloqueios";
import { lerEu } from "@/lib/servidor/central";
import { entra, eu, foraDoAr, json, navegador, PAINEL, pedidos, recomeca, responde } from "@/testes/imitacoes";

const roteador = vi.hoisted(() => ({ replace: vi.fn(), refresh: vi.fn() }));
vi.mock("next/headers", async () => (await import("@/testes/imitacoes")).cabecalhos);
vi.mock("next/navigation", async (original) => ({ ...(await original<object>()), useRouter: () => roteador }));

const UM = "00000000-0000-4000-8000-000000000001";
const DOIS = "00000000-0000-4000-8000-000000000002";
const bruno = (muda: Partial<Bloqueio> = {}): Bloqueio => ({
  id: UM, tipo: "pessoa", alvo: "bruno", nome: "Bruno Sá", equipe: "gerencia", motivo: "Suspeita de automação", quemBloqueou: "Diego Nunes",
  quando: "2026-12-29T14:58:00Z", ...muda,
});
const codex = () => bruno({ id: DOIS, tipo: "ia", alvo: "codex", nome: "codex", equipe: null, motivo: "Uso suspenso", quando: "2026-12-28T09:05:00Z" });
const pagina = (bloqueios: Bloqueio[], muda: Partial<PaginaDeBloqueios> = {}): PaginaDeBloqueios => ({
  bloqueios, mais: false, quantos: bloqueios.length, agora: "2026-12-29T15:00:00Z", fuso: "Europe/Lisbon", ...muda,
});
const mostra = (...args: Parameters<typeof pagina>) => responde({ "/api/bloqueios": ({ metodo }) => (metodo === "GET" ? json(pagina(...args)) : json({ id: UM, mensagem: "Bloqueio de Bruno Sá feito. 1 solicitação aberta foi cancelada." })) });
const recusaAoBloquear = (resposta: () => Response | Promise<Response>) => responde({ "/api/bloqueios": ({ metodo }) => (metodo === "GET" ? json(pagina([])) : resposta()) });

/** O navegador chama o painel, e o painel chama a central: aqui os dois andares são de verdade. */
function ligaONavegador() {
  const daCentral = globalThis.fetch;
  vi.stubGlobal("fetch", async (endereco: string | URL, opcoes: RequestInit = {}) => {
    const texto = String(endereco);
    if (!texto.startsWith("/")) return daCentral(endereco, opcoes);
    const pedido = new Request(PAINEL + texto, { ...opcoes, headers: { ...(opcoes.headers as object), host: "painel.teste", origin: PAINEL } });
    const [, , id] = new URL(pedido.url).pathname.split("/");
    if (id === "alvos") return alvos(pedido);
    return id === "bloquear" ? bloquear(pedido) : desbloquear(pedido, { params: Promise.resolve({ id }) });
  });
}
async function abre(pergunta = {}) {
  render(await Bloqueios({ searchParams: Promise.resolve(pergunta) }));
  ligaONavegador();
}
const clica = (nome: string) => fireEvent.click(screen.getByRole("button", { name: nome }));
/** "Pessoa" é também o nome de uma das opções de tipo: o campo de texto se acha pelo papel. */
const campo = (rotulo: string) => screen.getByRole(rotulo.startsWith("Motivo") ? "textbox" : "combobox", { name: rotulo });
const escreve = (rotulo: string, value: string) => fireEvent.change(campo(rotulo), { target: { value } });
const mandados = (fim: string) => pedidos.filter((p) => p.metodo === "POST" && p.url.pathname.startsWith("/api/bloqueios") && p.url.pathname.endsWith(fim));
async function escolhe(rotulo: string, comeco: string, opcao: RegExp) {
  escreve(rotulo, comeco);
  fireEvent.click(await screen.findByRole("option", { name: opcao }));
}

beforeEach(async () => {
  recomeca();
  roteador.replace.mockClear();
  roteador.refresh.mockClear();
  responde({
    "/api/eu": () => json(eu({ pessoa: "diego", nome: "Diego Nunes", equipe: "seguranca", telas: ["bloqueios"] })),
    "/api/bloqueios/alvos": ({ url }) => json({
      pessoa: [{ alvo: "bruno", nome: "Bruno Sá", equipe: "gerencia" }], ia: [{ alvo: "claude-code", nome: "claude-code", equipe: null }],
      ferramenta: [{ alvo: "ver_solicitacao", nome: "ver_solicitacao", equipe: null }],
    }[url.searchParams.get("tipo")!]),
  });
  mostra([bruno(), codex()]);
  await entra();
});

test("mostra o que está bloqueado, por quê, por quem e desde quando", async () => {
  await abre();

  expect(screen.getByRole("heading", { name: "Bloquear agora" })).toBeVisible();
  const ativos = screen.getByRole("complementary", { name: "Bloqueios ativos" });
  expect(ativos).toHaveTextContent("2bloqueios ativosDesbloquear também exige motivo e não traz de volta o que foi cancelado.");
  const [um, dois] = within(ativos).getAllByRole("listitem");
  expect(um).toHaveTextContent("Bruno SáBloqueadoPessoa, gerênciaSuspeita de automaçãoPor Diego Nunes, hoje às 14:58");
  expect(dois).toHaveTextContent("CodexBloqueadoIAUso suspensoPor Diego Nunes, 28/12 às 09:05");
});

test("sem nenhum bloqueio, diz zero e não mostra lista", async () => {
  mostra([]);

  await abre();

  const ativos = screen.getByRole("complementary", { name: "Bloqueios ativos" });
  expect(ativos).toHaveTextContent("0Ninguém está bloqueado");
  expect(within(ativos).queryByRole("list")).toBeNull();
});

test("bloqueia a pessoa escolhida, avisa, limpa o formulário e atualiza a lista", async () => {
  mostra([]);
  await abre();

  await escolhe("Pessoa", "bru", /Bruno Sá/);
  escreve("Motivo (obrigatório)", "Suspeita de automação");
  clica("Bloquear");
  expect(screen.getByRole("button", { name: "Bloqueando" })).toBeDisabled();

  expect(await screen.findByText("Bloqueio de Bruno Sá feito. 1 solicitação aberta foi cancelada.")).toBeVisible();
  expect(mandados("/bloqueios")).toHaveLength(1);
  expect(JSON.parse(mandados("/bloqueios")[0].texto)).toEqual({ tipo: "pessoa", alvo: "bruno", motivo: "Suspeita de automação" });
  expect(mandados("/bloqueios")[0].cabecalhos.get("authorization")).toBe("Bearer cracha-1");
  expect(roteador.refresh).toHaveBeenCalledTimes(1);
  expect(campo("Pessoa")).toHaveValue("");
  expect(campo("Motivo (obrigatório)")).toHaveValue("");
});

test.each([
  ["IA", "IA", "clau", /Claude Code/, "Vale para todas as pessoas que usam esta IA.", { tipo: "ia", alvo: "claude-code" }],
  ["Ferramenta", "Ferramenta", "ver", /ver_solicitacao/, "Vale para todas as pessoas e todas as IAs.", { tipo: "ferramenta", alvo: "ver_solicitacao" }],
])("bloqueia uma %s, e a ajuda diz a quem atinge", async (tipo, rotulo, comeco, opcao, ajuda, esperado) => {
  await abre();

  fireEvent.click(screen.getByRole("radio", { name: tipo }));
  expect(screen.getByRole("combobox", { name: rotulo })).toHaveAccessibleDescription(ajuda);
  escreve(rotulo, comeco);
  fireEvent.click(await screen.findByRole("option", { name: opcao }));
  escreve("Motivo (obrigatório)", "Revisão");
  clica("Bloquear");

  await waitFor(() => expect(mandados("/bloqueios")).toHaveLength(1));
  expect(JSON.parse(mandados("/bloqueios")[0].texto)).toEqual({ ...esperado, motivo: "Revisão" });
});

test("sem alvo e sem motivo nada é enviado, e cada campo diz o que falta", async () => {
  await abre();

  escreve("Motivo (obrigatório)", "   ");
  clica("Bloquear");

  expect(campo("Pessoa")).toHaveAccessibleDescription("Escreva o nome e escolha na lista");
  expect(campo("Pessoa")).toBeInvalid();
  expect(campo("Pessoa")).toHaveFocus();
  expect(campo("Motivo (obrigatório)")).toHaveAccessibleDescription("Escreva o motivo");
  expect(mandados("")).toHaveLength(0);
});

test("com a pessoa escolhida, o motivo em branco não é enviado", async () => {
  await abre();
  await escolhe("Pessoa", "bru", /Bruno Sá/);
  escreve("Motivo (obrigatório)", "   ");
  clica("Bloquear");

  expect(mandados("")).toHaveLength(0);
  expect(campo("Motivo (obrigatório)")).toHaveFocus();
});

test("trocar o nome sem escolher outro não bloqueia quem estava escolhido antes", async () => {
  await abre();
  await escolhe("Pessoa", "bru", /Bruno Sá/);
  escreve("Motivo (obrigatório)", "Revisão");

  escreve("Pessoa", "Carl");
  fireEvent.blur(campo("Pessoa"));
  clica("Bloquear");

  expect(mandados("")).toHaveLength(0);
  expect(campo("Pessoa")).toBeInvalid();
});

test("trocar de tipo esquece o alvo escolhido", async () => {
  await abre();
  await escolhe("Pessoa", "bru", /Bruno Sá/);
  escreve("Motivo (obrigatório)", "Revisão");

  fireEvent.click(screen.getByRole("radio", { name: "IA" }));
  clica("Bloquear");

  expect(mandados("")).toHaveLength(0);
});

test.each([
  ["já bloqueado", () => json({ detail: "Este bloqueio já existe: Bruno Sá já está bloqueado." }, 409), "Este bloqueio já existe: Bruno Sá já está bloqueado."],
  ["a si mesmo", () => json({ detail: "Você não pode bloquear a si mesmo." }, 409), "Você não pode bloquear a si mesmo."],
  ["central parada", foraDoAr, "Sistema fora do ar, tente de novo"],
])("%s: a tela explica, e o que foi escrito continua lá", async (_, resposta, frase) => {
  recusaAoBloquear(resposta);
  await abre();
  await escolhe("Pessoa", "bru", /Bruno Sá/);
  escreve("Motivo (obrigatório)", "Suspeita");
  clica("Bloquear");

  expect(await screen.findByRole("alert")).toHaveTextContent(frase);
  expect(campo("Pessoa")).toHaveValue("Bruno Sá");
  expect(campo("Motivo (obrigatório)")).toHaveValue("Suspeita");
  expect(screen.getByRole("button", { name: "Bloquear" })).toBeEnabled();
});

test.each([
  ["sessão encerrada", 401, {}, "/"],
  ["Diego foi bloqueado", 403, { motivo: "pessoa_bloqueada" }, "/?acesso=bloqueado"],
])("%s: sai da tela", async (_, codigo, corpo, destino) => {
  recusaAoBloquear(() => json(corpo, codigo));
  await abre();
  await escolhe("Pessoa", "bru", /Bruno Sá/);
  escreve("Motivo (obrigatório)", "Suspeita");
  clica("Bloquear");

  await waitFor(() => expect(roteador.replace).toHaveBeenCalledWith(destino));
});

test("desbloquear exige motivo, avisa e atualiza a lista", async () => {
  responde({ [`/api/bloqueios/${UM}/desbloquear`]: () => json({ id: UM, mensagem: "Desbloqueio feito. O que foi cancelado continua cancelado." }) });
  mostra([bruno()]);
  await abre();
  const motivo = campo("Motivo do desbloqueio (obrigatório)");

  clica("Confirmar desbloqueio");
  expect(motivo).toHaveAccessibleDescription("Escreva o motivo");
  expect(mandados("/desbloquear")).toHaveLength(0);

  fireEvent.change(motivo, { target: { value: "Era engano" } });
  clica("Confirmar desbloqueio");
  expect(await screen.findByText("Desbloqueio feito. O que foi cancelado continua cancelado.")).toBeVisible();
  expect(JSON.parse(mandados("/desbloquear")[0].texto)).toEqual({ motivo: "Era engano" });
  expect(roteador.refresh).toHaveBeenCalledTimes(1);
});

test("outra pessoa desbloqueou antes: a tela explica e atualiza", async () => {
  responde({ [`/api/bloqueios/${UM}/desbloquear`]: () => json({ detail: "Este bloqueio já não vale: alguém desbloqueou antes." }, 409) });
  mostra([bruno()]);
  await abre();
  escreve("Motivo do desbloqueio (obrigatório)", "Era engano");
  clica("Confirmar desbloqueio");

  expect(await screen.findByRole("alert")).toHaveTextContent("alguém desbloqueou antes");
  expect(roteador.refresh).toHaveBeenCalledTimes(1);
});

test("nenhum nome combina: a lista diz", async () => {
  responde({ "/api/bloqueios/alvos": () => json([]) });
  await abre();

  escreve("Pessoa", "zzz");
  expect(await screen.findByText("Ninguém com este nome")).toBeVisible();
  fireEvent.click(screen.getByRole("radio", { name: "Ferramenta" }));
  escreve("Ferramenta", "zzz");
  expect(await screen.findByText("Nada com este nome")).toBeVisible();
});

test("com muitos, a lista vem em páginas", async () => {
  mostra([bruno()], { mais: true, quantos: 120 });
  await abre({ pagina: "2" });

  expect(pedidos.find((p) => p.url.pathname === "/api/bloqueios")!.url.search).toBe("?pagina=2");
  expect(screen.getByRole("link", { name: "Anterior" })).toHaveAttribute("href", "/bloqueios");
  expect(screen.getByRole("link", { name: "Próxima" })).toHaveAttribute("href", "/bloqueios?pagina=3");
});

test("a central decide quem abre a tela, e parada mantém o título", async () => {
  responde({ "/api/bloqueios": () => json({ detail: "Sua equipe não tem permissão para esta tela." }, 403) });
  await expect(Bloqueios({ searchParams: Promise.resolve({}) })).rejects.toMatchObject({ digest: "NEXT_HTTP_ERROR_FALLBACK;403" });

  responde({ "/api/bloqueios": foraDoAr });
  render(await Bloqueios({ searchParams: Promise.resolve({}) }));
  expect(screen.getByRole("heading", { name: "Bloqueios" })).toBeVisible();
  expect(screen.getByRole("link", { name: "Tentar de novo" })).toHaveAttribute("href", "/bloqueios");
});

const vindo = (caminho: string, origin: string | undefined, body: string) =>
  new Request(PAINEL + caminho, { method: "POST", body, headers: { host: "painel.teste", ...(origin && { origin }) } });
const certo = JSON.stringify({ tipo: "pessoa", alvo: "bruno", motivo: "x" });
const solta = (id: string, body: string, origin: string | undefined = PAINEL) =>
  desbloquear(vindo(`/bloqueios/${id}/desbloquear`, origin, body), { params: Promise.resolve({ id }) });

test.each([["https://golpe.exemplo"], ["null"], [undefined], ["http://painel.teste.golpe.exemplo"]])("um pedido vindo de %s não bloqueia nem desbloqueia (CSRF)", async (origin) => {
  expect((await bloquear(vindo("/bloqueios/bloquear", origin, certo))).status).toBe(403);
  expect((await desbloquear(vindo(`/bloqueios/${UM}/desbloquear`, origin, certo), { params: Promise.resolve({ id: UM }) })).status).toBe(403);
  expect(mandados("")).toHaveLength(0);
});

test("id estranho e corpo grande ou malformado param no painel", async () => {
  expect((await solta("..%2F..%2Feu", certo)).status).toBe(404);
  for (const corpo of ["{", "[]", "null", "3", '{"motivo":3}', '{"motivo":["x"]}']) {
    expect((await solta(UM, corpo)).status).toBe(400);
    expect((await bloquear(vindo("/bloqueios/bloquear", PAINEL, corpo))).status).toBe(400);
  }
  expect((await bloquear(vindo("/bloqueios/bloquear", PAINEL, "x".repeat(70_000)))).status).toBe(413);
  expect(mandados("")).toHaveLength(0);
});

test("as sugestões conferem quem pede", async () => {
  await act(async () => undefined);
  navegador.cookie = undefined;
  expect((await alvos(new Request(`${PAINEL}/bloqueios/alvos?tipo=pessoa&comeca=b`))).status).toBe(401);
  expect((await lerEu()).tipo).toBe("sem-sessao");
});
