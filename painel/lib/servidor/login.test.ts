// @vitest-environment node
import { afterEach, beforeEach, expect, test, vi } from "vitest";
import { GET as entrar } from "@/app/entrar/route";
import { GET as volta } from "@/app/entrar/volta/route";
import { POST as sair } from "@/app/sair/route";
import { lerEu } from "@/lib/servidor/central";
import { crachas, cookieDe, EMISSOR, entra, eu, foraDoAr, json, navegador, PAINEL, pedidos, recomeca, responde } from "@/testes/imitacoes";

vi.mock("next/headers", async () => (await import("@/testes/imitacoes")).cabecalhos);

const MINUTO = 60_000;
const trocas = () => pedidos.filter((p) => p.url.pathname.endsWith("/token"));
const passam = (minutos: number) => vi.setSystemTime(Date.now() + minutos * MINUTO);
const pedeSair = (origem?: string) =>
  sair(new Request(`${PAINEL}/sair`, { method: "POST", headers: { host: "painel.teste", ...(origem ? { origin: origem } : {}) } }));

beforeEach(() => {
  vi.useFakeTimers({ now: new Date("2026-12-29T14:00:00Z"), toFake: ["Date"] });
  recomeca();
});
afterEach(() => vi.useRealTimers());

test("manda ao Keycloak com PKCE e um state que ninguém adivinha", async () => {
  const resposta = await entrar();

  const destino = new URL(resposta.headers.get("location")!);
  expect(resposta.status).toBe(303);
  expect(destino.origin + destino.pathname).toBe(`${EMISSOR}/protocol/openid-connect/auth`);
  expect(Object.fromEntries(destino.searchParams)).toMatchObject({
    client_id: "painel", response_type: "code", redirect_uri: `${PAINEL}/entrar/volta`, code_challenge_method: "S256", prompt: "login",
  });
  expect(destino.searchParams.get("state")!.length).toBeGreaterThanOrEqual(43);
  expect(destino.searchParams.get("code_challenge")).toHaveLength(43);
});

test("com o Keycloak em outro endereço por dentro, o servidor usa esse, e o navegador, o de fora", async () => {
  vi.stubEnv("KEYCLOAK_POR_DENTRO", "http://keycloak.dentro/realms/loja");
  const ida = await entrar();
  expect(ida.headers.get("location")).toMatch(`${EMISSOR}/protocol/openid-connect/auth?`);

  await entra();
  await pedeSair(PAINEL);

  const caminhos = pedidos.filter((p) => p.url.pathname.startsWith("/realms/")).map((p) => p.url.origin + p.url.pathname.split("/").at(-1));
  expect(new Set(caminhos)).toEqual(new Set(["http://keycloak.dentroopenid-configuration", "http://keycloak.dentrotoken", "http://keycloak.dentrologout"]));
});

test("o navegador recebe só um cookie HttpOnly, e nunca o crachá", async () => {
  const chegada = await entra();

  expect(chegada.headers.get("location")).toBe("/");
  expect(chegada.headers.getSetCookie()).toHaveLength(1);
  expect(chegada.headers.get("set-cookie")).toMatch(/^sessao=[\w-]{43}; Path=\/; HttpOnly; Secure; SameSite=Lax$/);
  expect(JSON.stringify([...chegada.headers]) + (await chegada.text())).not.toMatch(/cracha-|renova-/);
});

test("o cookie muda depois do login, e o de antes não entra", async () => {
  const antes = cookieDe(await entrar());
  await entra();

  expect(navegador.cookie).not.toBe(antes);
  navegador.cookie = antes;
  expect((await lerEu()).tipo).toBe("sem-sessao");
});

test("quem já entrou e abre o login de novo continua na mesma sessão", async () => {
  await entra();

  const resposta = await entrar();

  expect(resposta.headers.get("location")).toBe("/");
  expect(resposta.headers.get("set-cookie")).toBeNull();
});

test.each([
  ["state de outra pessoa", "code=abc&state=outro"],
  ["sem state", "code=abc"],
  ["sem código", "error=access_denied&state=x"],
])("a volta com %s não entra", async (_, pergunta) => {
  navegador.cookie = cookieDe(await entrar());

  const resposta = await volta(new Request(`${PAINEL}/entrar/volta?${pergunta}`));

  expect(resposta.headers.get("location")).toBe("/?login=recusado");
  expect(trocas()).toHaveLength(0);
});

test("a volta vale uma vez só", async () => {
  const ida = await entrar();
  const antes = cookieDe(ida);
  const state = new URL(ida.headers.get("location")!).searchParams.get("state");
  const chega = async () => {
    navegador.cookie = antes;
    return (await volta(new Request(`${PAINEL}/entrar/volta?code=abc&state=${state}`))).headers.get("location");
  };

  expect(await chega()).toBe("/");
  expect(await chega()).toBe("/?login=recusado");
});

test("a volta vale por 10 minutos", async () => {
  const ida = await entrar();
  navegador.cookie = cookieDe(ida);
  const state = new URL(ida.headers.get("location")!).searchParams.get("state");
  passam(11);

  const resposta = await volta(new Request(`${PAINEL}/entrar/volta?code=abc&state=${state}`));

  expect(resposta.headers.get("location")).toBe("/?login=recusado");
});

test("com o Keycloak parado, ninguém novo entra", async () => {
  responde({ "/.well-known/openid-configuration": foraDoAr });

  const resposta = await entrar();

  expect(resposta.headers.get("location")).toBe("/?login=fora");
});

test("se o Keycloak para no meio do login, a tela diz isso", async () => {
  responde({ "/protocol/openid-connect/token": foraDoAr });

  expect((await entra()).headers.get("location")).toBe("/?login=fora");
});

test("depois de 5 minutos o crachá é renovado no servidor, uma vez só, mesmo com pedidos juntos", async () => {
  await entra();
  passam(6);

  const respostas = await Promise.all([lerEu(), lerEu(), lerEu()]);

  expect(respostas.map((r) => r.tipo)).toEqual(["ok", "ok", "ok"]);
  expect(trocas()).toHaveLength(2);
  expect(trocas()[1].corpo.get("refresh_token")).toBe("renova-1");
  expect(pedidos.at(-1)!.cabecalhos.get("authorization")).toBe("Bearer cracha-2");
});

test("Keycloak parado na hora de renovar: login fora do ar, e a sessão continua quando ele volta", async () => {
  await entra();
  passam(6);
  responde({ "/protocol/openid-connect/token": () => new Response("", { status: 502 }) });
  expect((await lerEu()).tipo).toBe("login-fora");

  responde({ "/protocol/openid-connect/token": () => crachas() });
  expect((await lerEu()).tipo).toBe("ok");
});

test("Keycloak que recusa a renovação encerra a sessão", async () => {
  await entra();
  passam(6);
  responde({ "/protocol/openid-connect/token": () => json({ error: "invalid_grant" }, 400) });

  expect((await lerEu()).tipo).toBe("sem-sessao");
  responde({ "/protocol/openid-connect/token": () => crachas() });
  expect((await lerEu()).tipo).toBe("sem-sessao");
});

test("a sessão termina com 30 minutos sem uso", async () => {
  await entra();
  passam(29);
  expect((await lerEu()).tipo).toBe("ok");
  passam(29);
  expect((await lerEu()).tipo).toBe("ok");
  passam(31);
  expect((await lerEu()).tipo).toBe("sem-sessao");
});

test("a sessão termina com 8 horas, mesmo em uso", async () => {
  await entra();
  for (let i = 0; i < 23; i++) {
    passam(20);
    expect((await lerEu()).tipo).toBe("ok");
  }
  passam(20);

  expect((await lerEu()).tipo).toBe("sem-sessao");
});

test("pessoa bloqueada perde a sessão na hora", async () => {
  await entra();
  responde({ "/api/eu": () => json({ detail: "bloqueada", motivo: "pessoa_bloqueada" }, 403) });
  expect((await lerEu()).tipo).toBe("bloqueada");

  responde({ "/api/eu": () => json(eu()) });
  expect((await lerEu()).tipo).toBe("sem-sessao");
});

test("com a IA bloqueada, a pessoa continua no painel", async () => {
  await entra();
  for (const motivo of ["ia_bloqueada", "ferramenta_bloqueada", "sem_permissao"]) {
    responde({ "/api/eu": () => json({ detail: "não pode", motivo }, 403) });
    expect(await lerEu()).toEqual({ tipo: "sem-permissao", detalhe: "não pode" });
  }
  responde({ "/api/eu": () => json(eu()) });
  expect((await lerEu()).tipo).toBe("ok");
});

test("sair encerra aqui e no Keycloak", async () => {
  await entra();

  const resposta = await pedeSair(PAINEL);

  expect(resposta.status).toBe(303);
  expect(resposta.headers.get("location")).toBe("/");
  expect(resposta.headers.get("set-cookie")).toMatch(/^sessao=; .*Max-Age=0/);
  expect(pedidos.at(-1)!.url.pathname).toMatch(/logout$/);
  expect(pedidos.at(-1)!.corpo.get("refresh_token")).toBe("renova-1");
  expect((await lerEu()).tipo).toBe("sem-sessao");
});

test("sair funciona mesmo com o Keycloak parado", async () => {
  await entra();
  responde({ "/protocol/openid-connect/logout": foraDoAr });

  expect((await pedeSair(PAINEL)).status).toBe(303);
  expect((await lerEu()).tipo).toBe("sem-sessao");
});

test.each(["https://outro.exemplo", "null", undefined])("página de outro site (%s) não encerra a sessão", async (origem) => {
  await entra();

  expect((await pedeSair(origem)).status).toBe(403);
  expect((await lerEu()).tipo).toBe("ok");
});

test("quem só pede o login muitas vezes não enche a memória nem derruba quem já entrou", async () => {
  await entra();
  const minha = navegador.cookie;
  navegador.cookie = undefined;
  const { quantosNaMemoria } = await import("@/lib/servidor/sessoes");
  const antes = quantosNaMemoria();
  for (let i = 0; i < 1200; i++) await entrar();

  expect(quantosNaMemoria()).toBe(antes);
  navegador.cookie = minha;
  expect((await lerEu()).tipo).toBe("ok");
});

test("quem só pede o login muitas vezes não derruba quem está no meio do login", async () => {
  const ida = await entrar();
  for (let i = 0; i < 1200; i++) await entrar();

  navegador.cookie = cookieDe(ida);
  const state = new URL(ida.headers.get("location")!).searchParams.get("state");
  const resposta = await volta(new Request(`${PAINEL}/entrar/volta?code=abc&state=${state}`));

  expect(resposta.headers.get("location")).toBe("/");
});

test("o login pela metade vai fechado no cookie: não dá para ler nem mexer", async () => {
  const ida = await entrar();
  const cookie = cookieDe(ida)!;
  const state = new URL(ida.headers.get("location")!).searchParams.get("state")!;
  const bytes = Buffer.from(cookie, "base64url");
  expect(bytes.toString("latin1")).not.toContain(state);

  // Cada byte trocado, cada tamanho cortado: nada disso pode entrar nem dar erro.
  const mexidos = Array.from(bytes, (_, i) => Buffer.from(bytes.map((b, j) => (i === j ? b ^ 1 : b))));
  const cortados = Array.from(bytes, (_, i) => bytes.subarray(0, i));
  for (const outro of [...mexidos, ...cortados]) {
    navegador.cookie = outro.toString("base64url");
    const resposta = await volta(new Request(`${PAINEL}/entrar/volta?code=abc&state=${state}`));
    expect(resposta.headers.get("location")).toBe("/?login=recusado");
  }
  expect(trocas()).toHaveLength(0);
});
