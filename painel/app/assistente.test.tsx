import { act, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, expect, test, vi } from "vitest";
import { GET as conversaDeNovo } from "@/app/assistente/conversa/route";
import { POST as limpa } from "@/app/assistente/limpar/route";
import { POST as manda } from "@/app/assistente/mensagens/route";
import Assistente from "@/app/assistente/page";
import type { Acao, Mensagem } from "@/lib/assistente";
import { ASSISTENTE, crachasDe, entra, entraNoAssistente, eu, foraDoAr, json, navegador, PAINEL, pedidos, recomeca, responde } from "@/testes/imitacoes";

const vai = vi.hoisted(() => vi.fn());
vi.mock("next/headers", async () => (await import("@/testes/imitacoes")).cabecalhos);
vi.mock("next/navigation", async (original) => ({ ...(await original<object>()), useRouter: () => ({ replace: vai }) }));

const reembolso: Acao = {
  ferramenta: "reembolsar_pedido", pedido: "120", valor: "50.00", resultado: "concluído", mensagem: "Reembolso feito", solicitacao: null, dados: null,
};
const mensagem = (muda: Partial<Mensagem> = {}): Mensagem => ({
  id: "6d6b7a52-58c7-4c57-9c0f-3b8f4f1f6a11", texto: "reembolse 50 € do pedido 120", resposta: "Feito.", feito: [reembolso], aviso: null, respondendo: false, ...muda,
});
const comConversa = (mensagens: Mensagem[], demonstracao: boolean | null = true) => responde({ "/conversa": () => json({ mensagens, demonstracao }) });

/** A página fala com o painel, e o painel, com os outros. Aqui as rotas de verdade respondem à tela. */
const ROTAS: Record<string, (pedido: Request) => Promise<Response>> = {
  "/assistente/mensagens": manda, "/assistente/limpar": limpa, "/assistente/conversa": conversaDeNovo,
};
function ligaATela() {
  const porTras = globalThis.fetch;
  vi.stubGlobal("fetch", async (endereco: string, opcoes: RequestInit = {}) => {
    const rota = ROTAS[endereco];
    return rota ? rota(new Request(`${PAINEL}${endereco}`, { ...opcoes, headers: { host: "painel.teste", origin: PAINEL } })) : porTras(endereco, opcoes);
  });
}
async function abre(pergunta = {}) {
  await entra();
  await entraNoAssistente();
  render(await Assistente({ searchParams: Promise.resolve(pergunta) }));
  ligaATela();
}
const campo = () => screen.getByRole("textbox", { name: "Mensagem para o assistente" });
const mandadas = () => pedidos.filter((p) => p.url.pathname === "/conversa/mensagens").map((p) => JSON.parse(p.texto) as { id: string; texto: string });
/** O assistente que devolve a mensagem que recebeu, com isto por cima. */
const respondeCom = (muda: Partial<Mensagem>, demonstracao = true) =>
  responde({ "/conversa/mensagens": (p) => json({ mensagem: mensagem({ ...JSON.parse(p.texto), ...muda }), demonstracao }) });

beforeEach(() => {
  recomeca();
  vai.mockClear();
  responde({
    "/protocol/openid-connect/token": () => crachasDe("bruno"),
    "/api/eu": () => json(eu({ pessoa: "bruno", nome: "Bruno Sá", equipe: "gerencia", telas: ["assistente", "gastos"] })),
  });
});
afterEach(() => vi.useRealTimers());

test("abre vazia, com três exemplos que só preenchem o campo", async () => {
  await abre();

  expect(screen.getByRole("heading", { name: "Assistente" })).toBeVisible();
  expect(screen.getByText("Hoje: 12.400 de 100.000 tokens")).toBeVisible();
  const vazia = screen.getByRole("region", { name: "O que você precisa?" });
  const exemplos = within(vazia).getAllByRole("button");
  expect(exemplos).toHaveLength(3);
  await userEvent.click(exemplos[0]);

  expect(campo()).toHaveValue(exemplos[0].textContent);
  expect(campo()).toHaveFocus();
  expect(mandadas()).toHaveLength(0);
});

test("sem o crachá do assistente, vai buscá-lo", async () => {
  await entra();

  await expect(Assistente({ searchParams: Promise.resolve({}) })).rejects.toMatchObject({ digest: expect.stringContaining(";/assistente/entrar;") });
});

test("Keycloak parado: diz login fora do ar, e não fica indo e voltando", async () => {
  await entra();
  render(await Assistente({ searchParams: Promise.resolve({ login: "fora" }) }));

  expect(screen.getByRole("alert")).toHaveTextContent("Login fora do ar");
  expect(screen.getByRole("link", { name: "Tentar de novo" })).toHaveAttribute("href", "/assistente");
});

test("quem não tem a tela é recusado pela central", async () => {
  await entra();
  responde({ "/api/gastos/hoje": () => json({ motivo: "sem_permissao" }, 403) });

  await expect(Assistente({ searchParams: Promise.resolve({}) })).rejects.toMatchObject({ digest: "NEXT_HTTP_ERROR_FALLBACK;403" });
});

test("assistente parado: a tela diz que é ele, e as outras telas continuam à mão", async () => {
  responde({ "/conversa": foraDoAr });
  await abre();

  expect(screen.getByRole("alert")).toHaveTextContent("Assistente fora do ar, tente de novo");
  expect(screen.getByRole("heading", { name: "Assistente" })).toBeVisible();
  expect(screen.getByRole("link", { name: "Gastos" })).toHaveAttribute("href", "/gastos");
});

test("separa o texto da IA do que foi feito, com pedido, valor e resultado", async () => {
  comConversa([mensagem()]);
  await abre();

  const feito = screen.getByRole("region", { name: "Reembolso do pedido 120" });
  expect(feito).toHaveTextContent("50,00 €");
  expect(feito).toHaveTextContent("Concluído");
  expect(feito).toHaveTextContent("Informado pelo Porteiro");
  expect(screen.getByText("Escrito pela IA").parentElement).toHaveTextContent("Escrito pela IAFeito.");
  expect(feito).not.toHaveTextContent("Feito.");
});

test("a IA diz que reembolsou sem ter reembolsado: a tela diz que nada foi feito", async () => {
  comConversa([mensagem({ resposta: "Reembolsei 900 €.", feito: [] })]);
  await abre();

  expect(screen.getByText("Nada foi feito no Porteiro com esta mensagem.")).toBeVisible();
  expect(screen.queryByText("Informado pelo Porteiro")).toBeNull();
});

test("o texto da IA nunca vira link, imagem nem código", async () => {
  const escrito = '<img src=x onerror="alert(1)"> [clique](https://golpe.exemplo) **já**';
  comConversa([mensagem({ resposta: escrito, feito: [{ ...reembolso, mensagem: `Porteiro: ${escrito}`, pedido: escrito }] })]);
  await abre();

  expect(screen.getByText(escrito)).toBeVisible();
  expect(document.querySelector("main img, main a, main code, main strong")).toBeNull();
});

test.each([
  ["aguardando", "Aguardando aprovação", "Uma pessoa precisa aprovar no painel."],
  ["negado", "Negado", "passa do valor do pedido"],
  ["sem_resposta", "Sem resposta", "sem resposta: ainda não se sabe se foi pago"],
])("o resultado %s aparece escrito, com o que o Porteiro disse", async (resultado, escrito, dito) => {
  comConversa([mensagem({ feito: [{ ...reembolso, resultado, mensagem: dito }] })]);
  await abre();

  const feito = screen.getByRole("region", { name: "Reembolso do pedido 120" });
  expect(feito).toHaveTextContent(escrito);
  expect(feito).toHaveTextContent(new RegExp(dito, "i"));
});

test("a consulta mostra situação, data e valor, e diz que nada foi pago", async () => {
  const dados = { numero: 120, situacao: "entregue", data: "2026-12-02", valor: "480.00" };
  comConversa([mensagem({ feito: [{ ...reembolso, ferramenta: "consultar_pedido", valor: null, dados }] })]);
  await abre();

  const feito = screen.getByRole("region", { name: "Consulta do pedido 120" });
  expect(feito).toHaveTextContent("480,00 €");
  expect(feito).toHaveTextContent("Pedido entregue, de 02/12/2026. Nada foi pago.");
});

test("e aquele reembolso? A resposta do Porteiro vem com o pedido e o valor de antes", async () => {
  const pedida = { ...reembolso, valor: "300.00", resultado: "aguardando", solicitacao: "s1" };
  const vista = { ...reembolso, ferramenta: "ver_solicitacao", pedido: null, valor: null, resultado: "concluída", solicitacao: "s1" };
  comConversa([mensagem({ feito: [pedida] }), mensagem({ id: "outra", texto: "e aquele reembolso?", feito: [vista] })]);
  await abre();

  const [, depois] = screen.getAllByRole("region", { name: "Reembolso do pedido 120" });
  expect(depois).toHaveTextContent("300,00 €");
  expect(depois).toHaveTextContent("Concluído");
});

test("Enter envia, Shift+Enter quebra a linha, e a conta do dia anda", async () => {
  respondeCom({ resposta: "Pronto." });
  await abre();
  responde({ "/api/gastos/hoje": () => json({ tokens: 13100, teto: 100000, estimado: false, voltaEm: "2027-01-01T00:00:00Z" }) });

  await userEvent.type(campo(), "reembolse 50 €{Shift>}{Enter}{/Shift}do pedido 120{Enter}");

  expect(await screen.findByText("Pronto.")).toBeVisible();
  expect(mandadas()).toEqual([{ id: expect.stringMatching(/^[\da-f]{8}(-[\da-f]{4}){3}-[\da-f]{12}$/), texto: "reembolse 50 €\ndo pedido 120" }]);
  expect(campo()).toHaveValue("");
  expect(screen.getByText("Hoje: 13.100 de 100.000 tokens")).toBeVisible();
  expect(screen.getByText(/^Modelo de demonstração/)).toBeVisible();
});

test("dois cliques em enviar mandam uma mensagem só, e o botão diz Respondendo", async () => {
  let solta: (resposta: Response) => void = () => {};
  await abre();
  responde({ "/conversa/mensagens": () => new Promise<Response>((r) => { solta = r; }) });
  await userEvent.type(campo(), "olá");
  const botao = screen.getByRole("button", { name: "Enviar" });

  // Os dois antes de a tela se redesenhar, que é quando o botão ainda não está desligado.
  act(() => {
    botao.click();
    botao.click();
  });
  fireEvent.keyDown(campo(), { key: "Enter" });

  await waitFor(() => expect(mandadas()).toHaveLength(1));
  expect(screen.getByRole("button", { name: "Respondendo" })).toBeDisabled();
  expect(screen.getByText("olá")).toBeVisible();
  solta(json({ mensagem: mensagem({ ...mandadas()[0], resposta: "Oi." }), demonstracao: true }));
  expect(await screen.findByText("Oi.")).toBeVisible();
  expect(screen.getAllByText("olá")).toHaveLength(1);
  expect(mandadas()).toHaveLength(1);
});

test("sem resposta do assistente, o texto volta ao campo, e tentar de novo usa o mesmo id", async () => {
  await abre();
  responde({ "/conversa/mensagens": foraDoAr, "/conversa": foraDoAr });
  await userEvent.type(campo(), "reembolse 50 € do pedido 120{Enter}");
  expect(await screen.findByRole("alert")).toHaveTextContent("Assistente fora do ar, tente de novo");
  await waitFor(() => expect(campo()).toHaveValue("reembolse 50 € do pedido 120"));

  respondeCom({});
  await userEvent.click(screen.getByRole("button", { name: "Enviar" }));

  expect(await screen.findByRole("region", { name: "Reembolso do pedido 120" })).toBeVisible();
  expect(new Set(mandadas().map((m) => m.id)).size).toBe(1);
  expect(screen.queryByRole("alert")).toBeNull();
});

test("depois de uma falha, um texto diferente é outra mensagem", async () => {
  await abre();
  responde({ "/conversa/mensagens": foraDoAr });
  await userEvent.type(campo(), "olá{Enter}");
  await waitFor(() => expect(campo()).toHaveValue("olá"));

  await userEvent.type(campo(), " de novo{Enter}");

  await waitFor(() => expect(new Set(mandadas().map((m) => m.id)).size).toBe(2));
});

test("a resposta se perdeu, mas a mensagem chegou: a tela mostra o que foi feito", async () => {
  await abre();
  responde({ "/conversa/mensagens": foraDoAr, "/conversa": () => json({ mensagens: [mensagem({ id: mandadas()[0].id })], demonstracao: true }) });
  await userEvent.type(campo(), "reembolse 50 € do pedido 120{Enter}");

  expect(await screen.findByRole("region", { name: "Reembolso do pedido 120" })).toBeVisible();
  expect(campo()).toHaveValue("");
  expect(screen.queryByRole("alert")).toBeNull();
});

test("outra aba está falando: o aviso aparece, e o texto não se perde", async () => {
  await abre();
  responde({ "/conversa/mensagens": () => json({ motivo: "ocupada", detail: "Espere a resposta da mensagem anterior." }, 409) });
  await userEvent.type(campo(), "olá{Enter}");

  expect(await screen.findByRole("alert")).toHaveTextContent("Espere a resposta da mensagem anterior.");
  await waitFor(() => expect(campo()).toHaveValue("olá"));
});

test("recarregada no meio de uma resposta, a tela espera por ela sozinha", async () => {
  comConversa([mensagem({ respondendo: true, resposta: null, feito: [] })]);
  vi.useFakeTimers({ toFake: ["setInterval", "clearInterval"] });
  await abre();
  expect(screen.getByRole("button", { name: "Respondendo" })).toBeDisabled();
  expect(screen.queryByText("Nada foi feito no Porteiro com esta mensagem.")).toBeNull();
  comConversa([mensagem()]);

  vi.advanceTimersByTime(2000);
  vi.useRealTimers();

  expect(await screen.findByText("Feito.")).toBeVisible();
  expect(screen.getByRole("button", { name: "Enviar" })).toBeEnabled();
});

test("ao voltar para a aba, aparece o que foi dito na outra", async () => {
  await abre();
  comConversa([mensagem({ texto: "dito na outra aba" })]);

  fireEvent(document, new Event("visibilitychange"));

  expect(await screen.findByText("dito na outra aba")).toBeVisible();
});

test("o limite do dia acaba no meio: o que foi feito fica, com o aviso de quando volta", async () => {
  const aviso = { tipo: "teto_do_dia", texto: "O limite do dia acabou. Volta em 01/01, às 00:00.", volta_em: "2027-01-01T00:00:00Z" };
  respondeCom({ resposta: null, aviso });
  await abre();

  await userEvent.type(campo(), "reembolse 50 € do pedido 120{Enter}");

  expect(await screen.findByRole("region", { name: "Reembolso do pedido 120" })).toHaveTextContent("Concluído");
  expect(screen.getByText(aviso.texto)).toBeVisible();
  expect(screen.queryByText("Escrito pela IA")).toBeNull();
});

test("bloqueado no meio da resposta: a tela diz, mostra o que foi feito e não some", async () => {
  respondeCom({ resposta: null, aviso: { tipo: "pessoa_bloqueada", texto: "Você está bloqueado pela segurança.", volta_em: null } });
  await abre();
  responde({ "/api/gastos/hoje": () => json({ motivo: "pessoa_bloqueada" }, 403) });

  await userEvent.type(campo(), "reembolse 50 € do pedido 120{Enter}");

  expect(await screen.findByText("Você está bloqueado pela segurança.")).toBeVisible();
  expect(screen.getByRole("region", { name: "Reembolso do pedido 120" })).toBeVisible();
  expect(vai).not.toHaveBeenCalled();

  responde({ "/conversa/mensagens": () => json({ motivo: "pessoa_bloqueada" }, 403) });
  await userEvent.type(campo(), "e agora?{Enter}");
  await waitFor(() => expect(vai).toHaveBeenCalledWith("/?acesso=bloqueado"));
});

test("as regras mudam no meio da resposta: a tela mostra o que foi feito e o motivo, e a sessão continua", async () => {
  const consulta: Acao = { ...reembolso, ferramenta: "consultar_pedido", valor: null };
  const nao = "Sua equipe não pode usar o assistente.";
  respondeCom({
    resposta: null, aviso: { tipo: "sem_permissao", texto: nao, volta_em: null },
    feito: [{ ...consulta, mensagem: "Pedido encontrado" }, { ...consulta, pedido: "121", resultado: "negado", mensagem: "A equipe suporte não pode consultar pedidos." }],
  });
  await abre();

  await userEvent.type(campo(), "consulte os pedidos 120 e 121{Enter}");

  expect(await screen.findByText(nao)).toBeVisible();
  expect(screen.getByRole("region", { name: "Consulta do pedido 120" })).toBeVisible();
  expect(screen.getByRole("region", { name: "Consulta do pedido 121" })).toHaveTextContent("não pode consultar pedidos");

  // A mensagem seguinte é recusada inteira: a pessoa lê por quê, e continua no painel com o que escreveu.
  const recusado = () => json({ motivo: "sem_permissao", detail: nao }, 403);
  responde({ "/conversa/mensagens": recusado, "/conversa": recusado, "/api/gastos/hoje": () => json({ motivo: "sem_permissao" }, 403) });
  await userEvent.type(campo(), "e o 122?{Enter}");

  expect(await screen.findByRole("alert")).toHaveTextContent(nao);
  expect(campo()).toHaveValue("e o 122?");
  expect(vai).not.toHaveBeenCalled();
});

test("o teto cai para menos do que já foi gasto: a tela mostra o gasto e o teto novos", async () => {
  respondeCom({ resposta: null, feito: [], aviso: { tipo: "teto_do_dia", texto: "O limite do dia acabou.", volta_em: null } });
  await abre();
  expect(screen.getByText("Hoje: 12.400 de 100.000 tokens")).toBeVisible();
  responde({ "/api/gastos/hoje": () => json({ tokens: 12400, teto: 1000 }) });

  await userEvent.type(campo(), "olá{Enter}");

  expect(await screen.findByText("O limite do dia acabou.")).toBeVisible();
  expect(screen.getByText("Hoje: 12.400 de 1.000 tokens")).toBeVisible();
});

test.each([
  ["pessoa_bloqueada", "bloqueada"],
  ["sem_permissao", "sem-permissao"],
])("a tela que se atualiza não entrega a conversa a quem a central recusa: %s", async (motivo, erro) => {
  comConversa([mensagem()]);
  await entra();
  await entraNoAssistente();
  responde({ "/api/gastos/hoje": () => json({ motivo }, 403) });

  const resposta = await conversaDeNovo();

  expect(resposta.status).toBe(403);
  const lido = await resposta.json();
  expect(lido).toMatchObject({ erro });
  expect(lido).not.toHaveProperty("mensagens");
});

test("a central recusa o crachá e encerra a sessão: a tela que se atualiza não entrega a conversa", async () => {
  comConversa([mensagem()]);
  await entra();
  await entraNoAssistente();
  responde({ "/api/gastos/hoje": () => json({}, 401) });

  const resposta = await conversaDeNovo();

  expect(resposta.status).toBe(401);
  expect(await resposta.json()).not.toHaveProperty("mensagens");
});

test("bloqueado com a conversa aberta: Começar de novo é recusado, e a pessoa sai sabendo por quê", async () => {
  comConversa([mensagem()]);
  await abre();
  const recusado = () => json({ motivo: "sem_permissao", detail: "Você não pode usar o assistente." }, 403);
  responde({ "/conversa": recusado, "/conversa/limpar": recusado, "/api/gastos/hoje": () => json({ motivo: "pessoa_bloqueada" }, 403) });

  await userEvent.click(screen.getByRole("button", { name: "Começar de novo" }));

  await waitFor(() => expect(vai).toHaveBeenCalledWith("/?acesso=bloqueado"));
});

test("a IA bloqueada: a pessoa lê isso e continua no painel", async () => {
  await abre();
  responde({ "/conversa/mensagens": () => json({ motivo: "ia_bloqueada", detail: "A IA assistente está bloqueada pela segurança." }, 403) });

  await userEvent.type(campo(), "olá{Enter}");

  expect(await screen.findByRole("alert")).toHaveTextContent("A IA assistente está bloqueada pela segurança.");
  expect(vai).not.toHaveBeenCalled();
});

test("com a IA bloqueada, abrir a tela mostra o aviso, e não um erro do sistema", async () => {
  responde({ "/conversa": () => json({ motivo: "sem_permissao", detail: "Você não pode usar o assistente." }, 403) });
  await abre();

  expect(screen.getByRole("alert")).toHaveTextContent("Você não pode usar o assistente.");
  expect(campo()).toBeVisible();
});

test("Começar de novo apaga a conversa", async () => {
  comConversa([mensagem()]);
  responde({ "/conversa/limpar": () => new Response(null, { status: 204 }) });
  await abre();

  await userEvent.click(screen.getByRole("button", { name: "Começar de novo" }));

  expect(await screen.findByRole("region", { name: "O que você precisa?" })).toBeVisible();
  expect(screen.queryByText("Feito.")).toBeNull();
  expect(screen.getByText(/^Modelo de demonstração/)).toBeVisible();
});

test("com o Gemini, não fala em demonstração", async () => {
  comConversa([mensagem()], false);
  await abre();

  expect(screen.queryByText(/Modelo de demonstração/)).toBeNull();
});

const posta = (rota: typeof manda, corpo: object, origin: string) =>
  rota(new Request(`${PAINEL}/assistente/mensagens`, { method: "POST", body: JSON.stringify(corpo), headers: { host: "painel.teste", origin } }));

test("outro site não manda mensagem nem apaga a conversa", async () => {
  await entra();
  await entraNoAssistente();
  const antes = pedidos.length;

  expect((await posta(manda, { id: "x", texto: "reembolse" }, "https://golpe.exemplo")).status).toBe(403);
  expect((await posta(limpa, {}, "https://golpe.exemplo")).status).toBe(403);
  expect(pedidos).toHaveLength(antes);
});

test("sem sessão, ou sem o crachá do assistente, nenhuma rota responde", async () => {
  const codigos = async () => [
    (await posta(manda, { id: "x", texto: "olá" }, PAINEL)).status, (await posta(limpa, {}, PAINEL)).status, (await conversaDeNovo()).status,
  ];
  expect(await codigos()).toEqual([401, 401, 401]);
  await entra();
  expect(await codigos()).toEqual([401, 401, 401]);
  expect(pedidos.some((p) => p.url.origin === ASSISTENTE)).toBe(false);
  expect(navegador.cookie).toBeDefined();
});
