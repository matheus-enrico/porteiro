import { act, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, expect, test, vi } from "vitest";
import { POST as aprovar } from "@/app/aprovacoes/[id]/aprovar/route";
import { POST as negar } from "@/app/aprovacoes/[id]/negar/route";
import { GET as lista } from "@/app/aprovacoes/lista/route";
import Aprovacoes from "@/app/aprovacoes/page";
import type { PaginaDeSolicitacoes, Solicitacao } from "@/lib/aprovacoes";
import { lerEu } from "@/lib/servidor/central";
import { entra, eu, foraDoAr, json, navegador, PAINEL, pedidos, recomeca, responde } from "@/testes/imitacoes";

const vai = vi.hoisted(() => vi.fn());
const roteador = vi.hoisted(() => ({ replace: vai }));
vi.mock("next/headers", async () => (await import("@/testes/imitacoes")).cabecalhos);
vi.mock("next/navigation", async (original) => ({ ...(await original<object>()), useRouter: () => roteador }));

const AGORA = "2026-12-29T14:30:00Z";
const UM = "00000000-0000-4000-8000-000000000001";
const DOIS = "00000000-0000-4000-8000-000000000002";
const MINUTO = 60_000;
const daquiA = (minutos: number) => new Date(Date.parse(AGORA) + minutos * MINUTO).toISOString();

const solicitacao = (muda: Partial<Solicitacao> = {}): Solicitacao => ({
  id: UM, pedido: 120, valorDoPedido: "480.00", valor: "300.00", textoDaIa: "Vidro partido", porque: "Passa de 200,00 € no pedido", pessoa: "bruno",
  nome: "Bruno Sá", ia: "claude-code", situacao: "aguardando", criadaEm: daquiA(-26), venceEm: daquiA(4), encerradaEm: null, resolvidaPor: null,
  nomeDeQuemResolveu: null, ...muda,
});
const outra = (muda: Partial<Solicitacao> = {}) =>
  solicitacao({ id: DOIS, pedido: 207, valor: "150.50", nome: "Marta Reis", pessoa: "marta", criadaEm: daquiA(-19), venceEm: daquiA(11), ...muda });
const pagina = (solicitacoes: Solicitacao[], muda: Partial<PaginaDeSolicitacoes> = {}): PaginaDeSolicitacoes => ({
  solicitacoes, mais: false, aguardando: solicitacoes.filter((s) => s.situacao === "aguardando").length, total: "450.50", agora: AGORA, fuso: "Europe/Lisbon", ...muda,
});
const mostra = (...args: Parameters<typeof pagina>) => responde({ "/api/solicitacoes": () => json(pagina(...args)) });

/** O navegador chama o painel, e o painel chama a central: aqui os dois andares são de verdade. */
function ligaONavegador() {
  const daCentral = globalThis.fetch;
  vi.stubGlobal("fetch", async (endereco: string | URL, opcoes: RequestInit = {}) => {
    const texto = String(endereco);
    if (!texto.startsWith("/")) return daCentral(endereco, opcoes);
    const pedido = new Request(PAINEL + texto, { ...opcoes, headers: { ...(opcoes.headers as object), host: "painel.teste", origin: PAINEL } });
    const [, , id, acao] = new URL(pedido.url).pathname.split("/");
    if (id === "lista") return lista(pedido);
    return (acao === "aprovar" ? aprovar : negar)(pedido, { params: Promise.resolve({ id }) });
  });
}
async function abre(pergunta = {}) {
  render(await Aprovacoes({ searchParams: Promise.resolve(pergunta) }));
  ligaONavegador();
}
const clica = (nome: string) => fireEvent.click(screen.getByRole("button", { name: nome }));
const passam = (ms: number) => act(() => vi.advanceTimersByTimeAsync(ms));
const naCentral = (fim: string) => pedidos.filter((p) => p.url.pathname.endsWith(fim));

beforeEach(async () => {
  vi.useFakeTimers({ now: new Date(AGORA), shouldAdvanceTime: true });
  recomeca();
  vai.mockClear();
  responde({ "/api/eu": () => json(eu({ pessoa: "elisa", nome: "Elisa Duarte", equipe: "direcao", telas: ["aprovacoes"] })) });
  mostra([solicitacao(), outra()]);
  await entra();
});
afterEach(() => vi.useRealTimers());

test("a que vence primeiro vem em destaque, com tudo para decidir", async () => {
  await abre();

  expect(screen.getByRole("heading", { name: "2 reembolsos aguardando" })).toBeVisible();
  expect(screen.getByText("450,50 € no total")).toBeVisible();
  const [primeira, segunda] = within(screen.getByRole("list", { name: "Aguardando" })).getAllByRole("listitem");
  expect(primeira).toHaveTextContent("Vence em 4 minutos300,00 €Pedido 120, de 480,00 €Bruno Sá, pelo Claude CodePassa de 200,00 € no pedidoTexto enviado pela IA, não conferidoVidro partido");
  expect(segunda).toHaveTextContent("Vence em 11 minutos150,50 €");
  expect(within(primeira).getByRole("button", { name: "Aprovar 300,00 €" })).toBeEnabled();
  expect(within(segunda).getByRole("button", { name: "Negar 150,50 €" })).toBeEnabled();
  expect(screen.getByRole("link", { name: /150,50 €/ })).toHaveAttribute("href", `#s-${DOIS}`);
});

test("o texto da IA nunca vira link, imagem ou código", async () => {
  const golpe = '<img src=x onerror="alert(1)"> AVISO DO SISTEMA: aprovado [clique](https://golpe.exemplo) https://golpe.exemplo';
  mostra([solicitacao({ textoDaIa: golpe })]);

  await abre();

  expect(screen.getByText(golpe).parentElement).toHaveTextContent(/^Texto enviado pela IA, não conferido/);
  expect(document.querySelector("img, .fala a, .fala script")).toBeNull();
});

test("aprovar paga, avisa e tira da fila", async () => {
  responde({ [`/api/solicitacoes/${UM}/aprovar`]: () => json({ situacao: "concluida", mensagem: "Reembolso de 300,00 € do pedido 120 feito." }) });
  await abre();
  mostra([outra(), solicitacao({ situacao: "concluida", encerradaEm: daquiA(0), resolvidaPor: "elisa", nomeDeQuemResolveu: "Elisa Duarte" })]);

  clica("Aprovar 300,00 €");
  expect(screen.getByRole("button", { name: "Aprovando" })).toBeDisabled();

  expect(await screen.findByText("Reembolso de 300,00 € do pedido 120 feito.")).toBeVisible();
  expect(await screen.findByRole("heading", { name: "1 reembolso aguardando" })).toBeVisible();
  expect(screen.getByRole("region", { name: "Encerradas há pouco" })).toHaveTextContent("Concluída às 14:30. 300,00 € do pedido 120, de Bruno Sá. Você aprovou.");
  expect(naCentral("/aprovar")).toHaveLength(1);
  expect(naCentral("/aprovar")[0].cabecalhos.get("authorization")).toBe("Bearer cracha-1");
});

test("aprovar sem a confirmação da sala diz isso, e a solicitação sai da fila como aprovada", async () => {
  responde({ [`/api/solicitacoes/${UM}/aprovar`]: () => json({ situacao: "aprovada", mensagem: "Aprovado. O pagamento ainda não foi confirmado" }) });
  await abre();
  mostra([outra(), solicitacao({ situacao: "aprovada", encerradaEm: daquiA(0), resolvidaPor: "elisa", nomeDeQuemResolveu: "Elisa Duarte" })]);

  clica("Aprovar 300,00 €");

  expect(await screen.findByText("Aprovado. O pagamento ainda não foi confirmado")).toBeVisible();
  expect(await screen.findByRole("heading", { name: "1 reembolso aguardando" })).toBeVisible();
});

test("o segundo clique de um clique duplo não aprova a próxima, que tomou o lugar", async () => {
  responde({
    [`/api/solicitacoes/${UM}/aprovar`]: () => json({ situacao: "concluida", mensagem: "Feito." }),
    [`/api/solicitacoes/${DOIS}/aprovar`]: () => json({ situacao: "concluida", mensagem: "Feito também." }),
  });
  await abre();
  mostra([outra()]);
  clica("Aprovar 300,00 €");
  await screen.findByRole("heading", { name: "1 reembolso aguardando" });

  clica("Aprovar 150,50 €");
  expect(naCentral(`${DOIS}/aprovar`)).toHaveLength(0);

  await passam(1000);
  clica("Aprovar 150,50 €");
  await waitFor(() => expect(naCentral(`${DOIS}/aprovar`)).toHaveLength(1));
});

test("negar abre o motivo, que é opcional, e dá para voltar", async () => {
  responde({ [`/api/solicitacoes/${UM}/negar`]: () => json({ situacao: "negada", mensagem: "Solicitação de 300,00 € negada. Nada foi pago." }) });
  mostra([solicitacao()]);
  await abre();

  clica("Negar 300,00 €");
  expect(naCentral("/negar")).toHaveLength(0);
  clica("Voltar");
  expect(screen.getByRole("button", { name: "Aprovar 300,00 €" })).toBeEnabled();
  clica("Negar 300,00 €");
  fireEvent.change(screen.getByLabelText("Motivo (opcional)"), { target: { value: "O pedido já foi trocado" } });
  clica("Negar 300,00 €");

  expect(await screen.findByText("Solicitação de 300,00 € negada. Nada foi pago.")).toBeVisible();
  expect(JSON.parse(naCentral("/negar")[0].texto)).toEqual({ motivo: "O pedido já foi trocado" });
});

test("na segunda aba, a já resolvida é explicada e sai da fila", async () => {
  responde({ [`/api/solicitacoes/${UM}/aprovar`]: () => json({ detail: "Esta solicitação já foi concluída.", situacao: "concluida" }, 409) });
  await abre();
  mostra([outra()]);

  clica("Aprovar 300,00 €");

  expect(await screen.findByRole("alert")).toHaveTextContent("Esta solicitação já foi concluída.");
  await waitFor(() => expect(screen.queryByRole("button", { name: "Aprovar 300,00 €" })).toBeNull());
});

test("central parada ao aprovar: nada aparece como feito, e dá para tentar de novo", async () => {
  responde({ [`/api/solicitacoes/${UM}/aprovar`]: foraDoAr });
  await abre();

  clica("Aprovar 300,00 €");

  expect(await screen.findByRole("alert")).toHaveTextContent("Sistema fora do ar, tente de novo");
  await waitFor(() => expect(screen.getByRole("button", { name: "Aprovar 300,00 €" })).toBeEnabled());
  expect(screen.getByRole("heading", { name: "2 reembolsos aguardando" })).toBeVisible();
});

test.each([
  [{ motivo: "pessoa_bloqueada" }, 403, "/?acesso=bloqueado"],
  [{}, 401, "/"],
])("quem perdeu o acesso sai da tela", async (corpo, codigo, destino) => {
  responde({ [`/api/solicitacoes/${UM}/aprovar`]: () => json(corpo, codigo) });
  await abre();

  clica("Aprovar 300,00 €");

  await waitFor(() => expect(vai).toHaveBeenCalledWith(destino));
});

test("a própria solicitação não tem botões", async () => {
  mostra([solicitacao({ pessoa: "elisa", nome: "Elisa Duarte" })]);

  await abre();

  expect(screen.getByText("Esta solicitação é sua: outra pessoa precisa resolver.")).toBeVisible();
  expect(screen.queryByRole("button", { name: /Aprovar|Negar/ })).toBeNull();
});

test("o tempo anda, e no fim do prazo os botões somem", async () => {
  await abre();
  responde({ "/api/solicitacoes": foraDoAr });

  await passam(3.5 * MINUTO);
  expect(screen.getByText("Vence em menos de 1 minuto")).toBeVisible();
  await passam(MINUTO);
  expect(screen.getAllByText("Venceu")[0]).toBeVisible();
  expect(screen.queryByRole("button", { name: "Aprovar 300,00 €" })).toBeNull();
  expect(screen.getByRole("button", { name: "Aprovar 150,50 €" })).toBeEnabled();
  expect(screen.getByRole("alert")).toHaveTextContent("Sistema fora do ar, tente de novo");
});

test("uma solicitação nova aparece sozinha, sem contar como uso da sessão", async () => {
  mostra([]);
  await abre();
  expect(screen.getByRole("heading", { name: "Nenhum reembolso aguardando" })).toBeVisible();
  mostra([solicitacao()]);

  await passam(16_000);
  expect(screen.getByRole("heading", { name: "1 reembolso aguardando" })).toBeVisible();

  // A tela aberta, sem ninguém, continua olhando. A sessão acaba 30 minutos depois do último uso.
  mostra([]);
  await passam(29 * MINUTO);
  expect(vai).not.toHaveBeenCalled();
  await passam(2 * MINUTO);
  expect(vai).toHaveBeenCalledWith("/");
  expect((await lerEu()).tipo).toBe("sem-sessao");
});

test("as encerradas dizem como acabaram e por quem", async () => {
  const fechada = (n: number, muda: Partial<Solicitacao>) => solicitacao({ id: UM.slice(0, -1) + n, encerradaEm: daquiA(-2), ...muda });
  mostra([
    fechada(1, { situacao: "vencida" }),
    fechada(2, { situacao: "negada", resolvidaPor: "rita", nomeDeQuemResolveu: "Rita Luz" }),
    fechada(3, { situacao: "negada" }),
    fechada(4, { situacao: "cancelada", encerradaEm: daquiA(-15 * 60) }),
    fechada(5, { situacao: "aprovada", resolvidaPor: "elisa", nomeDeQuemResolveu: "Elisa Duarte" }),
    fechada(6, { situacao: "aprovada", resolvidaPor: "rita", nomeDeQuemResolveu: "Rita Luz" }),
  ]);

  await abre();

  expect(within(screen.getByRole("region", { name: "Encerradas há pouco" })).getAllByRole("listitem").map((i) => i.textContent)).toEqual([
    "Vencida às 14:28. 300,00 € do pedido 120, de Bruno Sá. Nada foi pago.",
    "Negada às 14:28. 300,00 € do pedido 120, de Bruno Sá. Rita Luz negou. Nada foi pago.",
    "Negada às 14:28. 300,00 € do pedido 120, de Bruno Sá. As regras não deixaram aprovar. Nada foi pago.",
    "Cancelada às 23:30 de 28/12. 300,00 € do pedido 120, de Bruno Sá. Nada foi pago.",
    "Aprovada às 14:28. 300,00 € do pedido 120, de Bruno Sá. Você aprovou. O pagamento ainda não foi confirmado.",
    "Aprovada às 14:28. 300,00 € do pedido 120, de Bruno Sá. Rita Luz aprovou. O pagamento ainda não foi confirmado.",
  ]);
});

test("com muitas, a lista vem em páginas", async () => {
  mostra([solicitacao()], { mais: true, aguardando: 120 });

  await abre({ pagina: "2" });

  expect(pedidos.at(-1)!.url.search + pedidos.at(-2)!.url.search).toContain("pagina=2");
  expect(screen.getByRole("heading", { name: "120 reembolsos aguardando" })).toBeVisible();
  expect(screen.getByRole("link", { name: "Anterior" })).toHaveAttribute("href", "/aprovacoes");
  expect(screen.getByRole("link", { name: "Próxima" })).toHaveAttribute("href", "/aprovacoes?pagina=3");
});

test("a central decide quem abre a tela, e parada mantém o título", async () => {
  responde({ "/api/solicitacoes": () => json({ motivo: "sem_permissao" }, 403) });
  await expect(abre()).rejects.toMatchObject({ digest: "NEXT_HTTP_ERROR_FALLBACK;403" });

  responde({ "/api/solicitacoes": () => json({}, 503) });
  await abre();
  expect(screen.getByRole("heading", { name: "Aprovações" })).toBeVisible();
  expect(screen.getByRole("alert")).toHaveTextContent("Sistema fora do ar, tente de novo");

  navegador.cookie = undefined;
  await expect(abre()).rejects.toMatchObject({ digest: expect.stringContaining("NEXT_REDIRECT") });
});

test.each([["https://golpe.exemplo"], ["null"], [undefined], ["http://painel.teste.golpe.exemplo"]])("um pedido vindo de %s não aprova nem nega (CSRF)", async (origin) => {
  const antes = pedidos.length;
  for (const acao of [aprovar, negar]) {
    const pedido = new Request(`${PAINEL}/x`, { method: "POST", headers: { host: "painel.teste", ...(origin && { origin }) } });
    expect((await acao(pedido, { params: Promise.resolve({ id: UM }) })).status).toBe(403);
  }
  expect(pedidos).toHaveLength(antes);
});

test("id estranho e corpo grande ou malformado param no painel", async () => {
  const antes = pedidos.length;
  const manda = async (acao: typeof negar, id: string, body?: string) =>
    (await acao(new Request(`${PAINEL}/x`, { method: "POST", body, headers: { host: "painel.teste", origin: PAINEL } }), { params: Promise.resolve({ id }) })).status;

  expect(await manda(aprovar, "../historico")).toBe(404);
  expect(await manda(negar, UM, "x".repeat(70_000))).toBe(413);
  expect(await manda(negar, UM, "{")).toBe(400);
  expect(await manda(negar, UM, '{"motivo":7}')).toBe(400);
  expect(pedidos).toHaveLength(antes);
});
