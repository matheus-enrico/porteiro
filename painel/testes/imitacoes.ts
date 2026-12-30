import { vi } from "vitest";

/** Imita o que fica fora do painel: o cookie do navegador, o Keycloak e a central. */
export const navegador = { cookie: undefined as string | undefined };

/** Cada teste põe no lugar de next/headers: vi.mock("next/headers", async () => (await import("@/testes/imitacoes")).cabecalhos). */
export const cabecalhos = {
  cookies: async () => ({ get: (nome: string) => (nome === "sessao" && navegador.cookie ? { name: nome, value: navegador.cookie } : undefined) }),
};

export const EMISSOR = "http://keycloak.teste/realms/loja";
export const CENTRAL = "http://central.teste";
export const PAINEL = "http://painel.teste";

export type Pedido = { url: URL; metodo: string; cabecalhos: Headers; corpo: URLSearchParams; texto: string };
type Resposta = Response | Promise<Response>;

export const pedidos: Pedido[] = [];
let rotas: Record<string, (pedido: Pedido) => Resposta> = {};

export const json = (corpo: unknown, status = 200) => Response.json(corpo, { status });
export const foraDoAr = () => Promise.reject(new TypeError("fetch failed"));

let vez = 0;
export const crachas = (duracao = 300) => {
  vez += 1;
  return json({ access_token: `cracha-${vez}`, refresh_token: `renova-${vez}`, expires_in: duracao });
};

export const eu = (muda: object = {}) => ({ pessoa: "carla", nome: "Carla Pinto", equipe: "auditoria", telas: ["historico"], aviso: null, ...muda });

export function responde(novas: Record<string, (pedido: Pedido) => Resposta>) {
  rotas = { ...rotas, ...novas };
}

export function recomeca() {
  navegador.cookie = undefined;
  pedidos.length = 0;
  vez = 0;
  rotas = {
    "/.well-known/openid-configuration": () => json({}),
    "/protocol/openid-connect/token": () => crachas(),
    "/protocol/openid-connect/logout": () => new Response(null, { status: 204 }),
    "/api/eu": () => json(eu()),
  };
  vi.stubEnv("KEYCLOAK_ISSUER", EMISSOR);
  vi.stubEnv("URL_CENTRAL", CENTRAL);
  vi.stubEnv("URL_PAINEL", PAINEL);
  vi.stubEnv("__NEXT_EXPERIMENTAL_AUTH_INTERRUPTS", "true");
  vi.stubGlobal("fetch", async (endereco: string | URL, opcoes: RequestInit = {}) => {
    const url = new URL(endereco);
    const pedido = { url, metodo: opcoes.method ?? "GET", cabecalhos: new Headers(opcoes.headers), corpo: new URLSearchParams(String(opcoes.body ?? "")), texto: String(opcoes.body ?? "") };
    pedidos.push(pedido);
    const rota = rotas[url.pathname.replace("/realms/loja", "")];
    if (!rota) throw new Error(`Ninguém imita ${url}`);
    return rota(pedido);
  });
}

export const cookieDe = (resposta: Response) => /^sessao=([^;]+)/.exec(resposta.headers.get("set-cookie") ?? "")?.[1];

/** Entra como o navegador faria: pede o login, volta do Keycloak e guarda o cookie. */
export async function entra() {
  const { GET: entrar } = await import("@/app/entrar/route");
  const { GET: volta } = await import("@/app/entrar/volta/route");
  const ida = await entrar();
  navegador.cookie = cookieDe(ida);
  const state = new URL(ida.headers.get("location")!).searchParams.get("state");
  const chegada = await volta(new Request(`${PAINEL}/entrar/volta?code=abc&state=${state}`));
  navegador.cookie = cookieDe(chegada);
  return chegada;
}
