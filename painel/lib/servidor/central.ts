import { cache } from "react";
import type { Eu, LinhaDoHistorico, PaginaDoHistorico, PessoaSugerida } from "@/lib/historico";
import { LoginForaDoAr, LoginRecusado, renova } from "./keycloak";
import { encerra, idDoCookie, usa, type Sessao } from "./sessoes";

const ESPERA = 5000;
/** Renova um pouco antes, para o crachá não vencer no caminho. */
const FOLGA = 30_000;

export type Falha = "sem-sessao" | "bloqueada" | "sem-permissao" | "login-fora" | "fora" | "recusado";
export type Lido<T> = { tipo: "ok"; dados: T } | { tipo: Falha };

/** Pedidos juntos esperam a mesma renovação: o Keycloak pode recusar a segunda. */
async function crachaValido(sessao: Sessao) {
  if (sessao.crachas.venceEm - Date.now() > FOLGA) return sessao.crachas.acesso;
  sessao.renovando ??= renova(sessao.crachas)
    .then((novos) => {
      sessao.crachas = novos;
    })
    .finally(() => {
      sessao.renovando = undefined;
    });
  await sessao.renovando;
  return sessao.crachas.acesso;
}

function falhaDoLogin(erro: unknown, id: string): Falha {
  if (erro instanceof LoginForaDoAr) return "login-fora";
  if (!(erro instanceof LoginRecusado)) throw erro;
  encerra(id);
  return "sem-sessao";
}

async function falhaDaCentral(resposta: Response, id: string): Promise<Falha> {
  if (resposta.status === 401) {
    encerra(id);
    return "sem-sessao";
  }
  if (resposta.status === 403) {
    const corpo = await resposta.json().catch(() => ({}));
    if (!corpo.bloqueada) return "sem-permissao";
    encerra(id);
    return "bloqueada";
  }
  return resposta.status < 500 ? "recusado" : "fora";
}

async function le<T>(caminho: string): Promise<Lido<T>> {
  const id = await idDoCookie();
  const sessao = usa(id);
  if (!sessao) return { tipo: "sem-sessao" };
  let cracha: string;
  try {
    cracha = await crachaValido(sessao);
  } catch (erro) {
    return { tipo: falhaDoLogin(erro, id) };
  }
  try {
    const resposta = await fetch(`${process.env.URL_CENTRAL}/api/${caminho}`, {
      headers: { Authorization: `Bearer ${cracha}` },
      cache: "no-store",
      signal: AbortSignal.timeout(ESPERA),
    });
    return resposta.ok ? { tipo: "ok", dados: (await resposta.json()) as T } : { tipo: await falhaDaCentral(resposta, id) };
  } catch {
    return { tipo: "fora" };
  }
}

/** Página e "sem permissão" perguntam a mesma coisa no mesmo pedido: a central responde uma vez. */
export const lerEu = cache(() => le<Eu>("eu"));
export const lerHistorico = (pergunta: URLSearchParams) => le<PaginaDoHistorico>(`historico?${pergunta}`);
export const lerCaminho = (linha: number) => le<LinhaDoHistorico[]>(`historico/${linha}`);
export const sugerePessoas = (comeca: string) => le<PessoaSugerida[]>(`historico/pessoas?${new URLSearchParams({ comeca })}`);
