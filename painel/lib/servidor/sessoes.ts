import { randomBytes } from "node:crypto";
import { cookies } from "next/headers";
import type { Crachas } from "./keycloak";

const MINUTO = 60_000;
const SEM_USO = 30 * MINUTO;
const NO_TOTAL = 8 * 60 * MINUTO;
const PARA_ENTRAR = 10 * MINUTO;
/** Pedir o login não exige nada de ninguém: sem um teto, encheria a memória. */
const ENTRANDO_NO_MAXIMO = 1000;

export type Entrando = { state: string; prova: string; criada: number };
export type Sessao = { crachas: Crachas; criada: number; usada: number; renovando?: Promise<void> };

// O Next monta páginas e rotas em pacotes separados: só o globalThis é o mesmo para todos.
// Fica só na memória, de propósito: reiniciar o painel pede novo login.
const guarda = globalThis as unknown as { porteiro?: { sessoes: Map<string, Sessao>; entrando: Map<string, Entrando> } };
const { sessoes, entrando } = (guarda.porteiro ??= { sessoes: new Map(), entrando: new Map() });

export const segredo = () => randomBytes(32).toString("base64url");
export const quantosEntrando = () => entrando.size;

const vale = (s: Sessao) => Date.now() - s.usada < SEM_USO && Date.now() - s.criada < NO_TOTAL;

function limpa() {
  for (const [id, s] of sessoes) if (!vale(s)) sessoes.delete(id);
  for (const [id, e] of entrando) if (Date.now() - e.criada >= PARA_ENTRAR || entrando.size >= ENTRANDO_NO_MAXIMO) entrando.delete(id);
}

export async function idDoCookie() {
  return (await cookies()).get("sessao")?.value ?? "";
}

export function comecaLogin(entrada: Omit<Entrando, "criada">) {
  limpa();
  const id = segredo();
  entrando.set(id, { ...entrada, criada: Date.now() });
  return id;
}

/** Cada pedido de login serve uma vez só. */
export function terminaLogin(id: string) {
  const pedido = entrando.get(id);
  entrando.delete(id);
  return pedido && Date.now() - pedido.criada < PARA_ENTRAR ? pedido : undefined;
}

export function abre(crachas: Crachas) {
  limpa();
  const id = segredo();
  sessoes.set(id, { crachas, criada: Date.now(), usada: Date.now() });
  return id;
}

export function usa(id: string) {
  const sessao = sessoes.get(id);
  if (!sessao) return undefined;
  if (!vale(sessao)) {
    sessoes.delete(id);
    return undefined;
  }
  sessao.usada = Date.now();
  return sessao;
}

export function encerra(id: string) {
  const sessao = sessoes.get(id);
  sessoes.delete(id);
  return sessao;
}

export const cookieDaSessao = (id: string) => `sessao=${id}; Path=/; HttpOnly; Secure; SameSite=Lax${id ? "" : "; Max-Age=0"}`;
