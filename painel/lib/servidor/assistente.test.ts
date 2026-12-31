// @vitest-environment node
import { afterEach, beforeEach, expect, test, vi } from "vitest";
import { GET as pedeCracha } from "@/app/assistente/entrar/route";
import { GET as volta } from "@/app/entrar/volta/route";
import { lerEu } from "@/lib/servidor/central";
import { ASSISTENTE, crachas, crachasDe, EMISSOR, entra, entraNoAssistente, foraDoAr, json, navegador, PAINEL, pedidos, recomeca, responde } from "@/testes/imitacoes";

vi.mock("next/headers", async () => (await import("@/testes/imitacoes")).cabecalhos);

const trocas = () => pedidos.filter((p) => p.url.pathname.endsWith("/token"));
const destino = (resposta: Response) => resposta.headers.get("location")!;
const estado = async () => new URL(destino(await pedeCracha())).searchParams.get("state");
const chega = (pergunta: string) => volta(new Request(`${PAINEL}/entrar/volta?${pergunta}`));

beforeEach(() => {
  vi.useFakeTimers({ now: new Date("2026-12-31T14:00:00Z"), toFake: ["Date"] });
  recomeca();
  responde({ "/protocol/openid-connect/token": () => crachasDe("bruno") });
});
afterEach(() => vi.useRealTimers());

test("pede o crachá do assistente sem tela de login, com PKCE", async () => {
  await entra();

  const ida = new URL(destino(await pedeCracha()));

  expect(ida.origin + ida.pathname).toBe(`${EMISSOR}/protocol/openid-connect/auth`);
  expect(Object.fromEntries(ida.searchParams)).toMatchObject({
    client_id: "assistente", prompt: "none", response_type: "code", redirect_uri: `${PAINEL}/entrar/volta`, code_challenge_method: "S256",
  });
  expect(ida.searchParams.get("state")!.length).toBeGreaterThanOrEqual(43);
});

test("sem sessão no painel, não pede nada ao Keycloak", async () => {
  expect(destino(await pedeCracha())).toBe("/");
  expect(pedidos).toHaveLength(0);
});

test("na volta, guarda o crachá só no servidor, e a sessão continua a mesma", async () => {
  await entra();
  const cookie = navegador.cookie;

  const chegada = await entraNoAssistente();

  expect(destino(chegada)).toBe("/assistente");
  expect(chegada.headers.get("set-cookie")).toBeNull();
  expect(JSON.stringify([...chegada.headers]) + (await chegada.text())).not.toMatch(/eyJ|renova-/);
  expect(trocas().at(-1)!.corpo.get("client_id")).toBe("assistente");
  expect(navegador.cookie).toBe(cookie);
  expect(destino(await pedeCracha())).toBe("/assistente");
});

test("duas abas abertas juntas: as duas voltas servem", async () => {
  await entra();
  const [uma, outra] = [await estado(), await estado()];

  expect(destino(await chega(`code=a&state=${uma}`))).toBe("/assistente");
  expect(destino(await chega(`code=b&state=${outra}`))).toBe("/assistente");
});

test("se o Keycloak devolver outra pessoa, recusa e pede novo login", async () => {
  await entra();
  const state = await estado();
  responde({ "/protocol/openid-connect/token": () => crachasDe("carla") });

  const chegada = await chega(`code=abc&state=${state}`);

  expect(destino(chegada)).toBe("/?login=outra");
  expect(chegada.headers.get("set-cookie")).toMatch(/^sessao=; .*Max-Age=0/);
  expect((await lerEu()).tipo).toBe("sem-sessao");
});

test("crachá que não dá para ler conta como o de outra pessoa", async () => {
  await entra();
  const state = await estado();
  responde({ "/protocol/openid-connect/token": () => crachas() });

  expect(destino(await chega(`code=abc&state=${state}`))).toBe("/?login=outra");
});

test("se o login do Keycloak acabou, o painel pede outro", async () => {
  await entra();
  const state = await estado();

  expect(destino(await chega(`error=login_required&state=${state}`))).toBe("/?login=recusado");
  expect((await lerEu()).tipo).toBe("sem-sessao");
});

test("uma volta com o state errado não troca nada, e a sessão continua", async () => {
  await entra();
  await estado();
  const antes = trocas().length;

  expect(destino(await chega("code=abc&state=outro"))).toBe("/?login=recusado");
  expect(trocas()).toHaveLength(antes);
  expect((await lerEu()).tipo).toBe("ok");
});

test("Keycloak parado: a tela do assistente avisa, e a sessão continua", async () => {
  await entra();
  const state = await estado();
  responde({ "/protocol/openid-connect/token": foraDoAr, "/.well-known/openid-configuration": foraDoAr });

  expect(destino(await pedeCracha())).toBe("/assistente?login=fora");
  expect(destino(await chega(`code=abc&state=${state}`))).toBe("/assistente?login=fora");
  expect((await lerEu()).tipo).toBe("ok");
});

const conversa = async () => (await import("@/lib/servidor/assistente")).lerConversa();
const passam = (segundos: number) => vi.setSystemTime(Date.now() + segundos * 1000);

test("fala com o assistente com o crachá dele, e nunca com o do painel", async () => {
  await entra();
  await entraNoAssistente();
  const doAssistente = trocas().length;

  expect(await conversa()).toEqual({ tipo: "ok", dados: { mensagens: [], demonstracao: null } });

  const pedido = pedidos.at(-1)!;
  expect(pedido.url.origin).toBe(ASSISTENTE);
  const cracha = JSON.parse(Buffer.from(pedido.cabecalhos.get("authorization")!.split(".")[1], "base64url").toString());
  expect(cracha.vez).toBe(doAssistente);
});

test("renova o crachá do assistente quando faltam menos de 90 segundos, uma vez só, e não o do painel", async () => {
  await entra();
  await entraNoAssistente();
  const antes = trocas().length;
  passam(209);
  await conversa();
  expect(trocas()).toHaveLength(antes);

  passam(2);
  await Promise.all([conversa(), conversa(), conversa()]);

  expect(trocas()).toHaveLength(antes + 1);
  expect(Object.fromEntries(trocas().at(-1)!.corpo)).toMatchObject({ client_id: "assistente", grant_type: "refresh_token" });
  await lerEu();
  expect(trocas()).toHaveLength(antes + 1);
});

test("sem o crachá do assistente, diz que falta, sem perguntar", async () => {
  await entra();

  expect((await conversa()).tipo).toBe("sem-cracha");
  expect(pedidos.some((p) => p.url.origin === ASSISTENTE)).toBe(false);
});

test.each([
  ["pessoa_bloqueada", "bloqueada", "sem-sessao"],
  ["ia_bloqueada", "sem-permissao", "ok"],
])("403 com %s: a sessão só acaba quando a bloqueada é a pessoa", async (motivo, tipo, depois) => {
  await entra();
  await entraNoAssistente();
  responde({ "/conversa": () => json({ motivo, detail: "Bloqueio." }, 403) });

  expect((await conversa()).tipo).toBe(tipo);
  expect((await lerEu()).tipo).toBe(depois);
});

test("assistente parado: diz que é ele, e não o sistema todo", async () => {
  await entra();
  await entraNoAssistente();
  responde({ "/conversa": foraDoAr });

  expect(await conversa()).toEqual({ tipo: "fora", detalhe: "Assistente fora do ar, tente de novo" });
});
