import { createCipheriv, createDecipheriv, randomBytes } from "node:crypto";
import { cookies } from "next/headers";
import type { Crachas } from "./keycloak";

const MINUTO = 60_000;
const SEM_USO = 30 * MINUTO;
const NO_TOTAL = 8 * 60 * MINUTO;
const PARA_ENTRAR = 10 * MINUTO;
const CIFRA = "aes-256-gcm";
const [TAMANHO_DO_IV, TAMANHO_DO_SELO] = [12, 16];

export type Entrando = { state: string; prova: string; criada: number };
export type Guardado = { crachas: Crachas; renovando?: Promise<void> };
/** O crachá do painel, e o do assistente depois que a pessoa abre aquela tela. `pedindo`: a ida ao Keycloak para buscá-lo. */
export type Sessao = Guardado & { criada: number; usada: number; assistente?: Guardado; pedindo?: { state: string; prova: string } };

// O Next monta páginas e rotas em pacotes separados: só o globalThis é o mesmo para todos.
// Fica só na memória, de propósito: reiniciar o painel pede novo login.
type Memoria = { sessoes: Map<string, Sessao>; usados: Map<string, number>; chave: Buffer };
const guarda = globalThis as unknown as { porteiro?: Memoria };
/** `usados`: o state de cada login que deu certo, e quando ele começou. */
const { sessoes, usados, chave } = (guarda.porteiro ??= { sessoes: new Map(), usados: new Map(), chave: randomBytes(32) });

export const segredo = () => randomBytes(32).toString("base64url");
export const quantosNaMemoria = () => sessoes.size + usados.size;

const vale = (s: Sessao) => Date.now() - s.usada < SEM_USO && Date.now() - s.criada < NO_TOTAL;

function limpa() {
  for (const [id, s] of sessoes) if (!vale(s)) sessoes.delete(id);
  for (const [state, criada] of usados) if (Date.now() - criada >= PARA_ENTRAR) usados.delete(state);
}

export async function idDoCookie() {
  return (await cookies()).get("sessao")?.value ?? "";
}

/**
 * O login pela metade vai cifrado no cookie, e não na memória: pedi-lo não exige nada de ninguém,
 * e quem pedisse muitos encheria a memória ou tomaria o lugar dos outros.
 */
export function comecaLogin(entrada: Omit<Entrando, "criada">) {
  const iv = randomBytes(TAMANHO_DO_IV);
  const cifra = createCipheriv(CIFRA, chave, iv, { authTagLength: TAMANHO_DO_SELO });
  const dados = Buffer.concat([cifra.update(JSON.stringify({ ...entrada, criada: Date.now() })), cifra.final()]);
  return Buffer.concat([iv, cifra.getAuthTag(), dados]).toString("base64url");
}

export function loginComecado(cookie: string): Entrando | undefined {
  const bytes = Buffer.from(cookie, "base64url");
  const inicio = TAMANHO_DO_IV + TAMANHO_DO_SELO;
  if (bytes.length <= inicio) return undefined;
  const decifra = createDecipheriv(CIFRA, chave, bytes.subarray(0, TAMANHO_DO_IV), { authTagLength: TAMANHO_DO_SELO });
  decifra.setAuthTag(bytes.subarray(TAMANHO_DO_IV, inicio));
  let login: Entrando;
  try {
    login = JSON.parse(Buffer.concat([decifra.update(bytes.subarray(inicio)), decifra.final()]).toString());
  } catch {
    // Cookie de sessão, mexido, ou de antes de o painel reiniciar: é como não ter começado.
    return undefined;
  }
  return Date.now() - login.criada < PARA_ENTRAR ? login : undefined;
}

/** Cada login serve uma vez só. Só o que o Keycloak aceitou chega aqui: ninguém enche esta lista sem ter senha. */
export function gastaLogin({ state, criada }: Entrando) {
  if (usados.has(state)) return false;
  usados.set(state, criada);
  return true;
}

export function abre(crachas: Crachas) {
  limpa();
  const id = segredo();
  sessoes.set(id, { crachas, criada: Date.now(), usada: Date.now() });
  return id;
}

/** `conta` diz se é a pessoa usando. A tela que se atualiza sozinha não conta: senão, aberta e esquecida, a sessão nunca acabaria. */
export function usa(id: string, conta = true) {
  const sessao = sessoes.get(id);
  if (!sessao) return undefined;
  if (!vale(sessao)) {
    sessoes.delete(id);
    return undefined;
  }
  if (conta) sessao.usada = Date.now();
  return sessao;
}

export function encerra(id: string) {
  const sessao = sessoes.get(id);
  sessoes.delete(id);
  return sessao;
}

export const cookieDaSessao = (id: string) => `sessao=${id}; Path=/; HttpOnly; Secure; SameSite=Lax${id ? "" : "; Max-Age=0"}`;
