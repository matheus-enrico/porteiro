import { cache } from "react";
import type { Acao, PaginaDeSolicitacoes } from "@/lib/aprovacoes";
import type { AlvoSugerido, PaginaDeBloqueios } from "@/lib/bloqueios";
import type { Eu, LinhaDoHistorico, PaginaDoHistorico, PessoaSugerida } from "@/lib/historico";
import { LoginForaDoAr, LoginRecusado, renova } from "./keycloak";
import { encerra, idDoCookie, usa, type Sessao } from "./sessoes";

const ESPERA = 5000;
/** Renova um pouco antes, para o crachá não vencer no caminho. */
const FOLGA = 30_000;

export type Falha = "sem-sessao" | "bloqueada" | "sem-permissao" | "login-fora" | "fora" | "recusado";
/** `codigo` e `detalhe` são os da central, quando ela explicou a recusa. */
export type Recusa = { tipo: Falha; codigo?: number; detalhe?: string };
export type Lido<T> = { tipo: "ok"; dados: T } | Recusa;
type Feito = { id: string; mensagem: string };
type Opcoes = { metodo?: "POST"; corpo?: object; semUso?: boolean };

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

async function falhaDaCentral(resposta: Response, id: string): Promise<Recusa> {
  if (resposta.status >= 500) return { tipo: "fora" };
  if (resposta.status === 401) {
    encerra(id);
    return { tipo: "sem-sessao" };
  }
  const corpo = await resposta.json().catch(() => ({}));
  if (resposta.status !== 403) return { tipo: "recusado", codigo: resposta.status, detalhe: corpo.detail };
  if (corpo.motivo !== "pessoa_bloqueada") return { tipo: "sem-permissao", detalhe: corpo.detail };
  encerra(id);
  return { tipo: "bloqueada" };
}

async function pede<T>(caminho: string, { metodo, corpo, semUso }: Opcoes = {}): Promise<Lido<T>> {
  const id = await idDoCookie();
  const sessao = usa(id, !semUso);
  if (!sessao) return { tipo: "sem-sessao" };
  let cracha: string;
  try {
    cracha = await crachaValido(sessao);
  } catch (erro) {
    return { tipo: falhaDoLogin(erro, id) };
  }
  try {
    const resposta = await fetch(`${process.env.URL_CENTRAL}/api/${caminho}`, {
      method: metodo,
      headers: { Authorization: `Bearer ${cracha}`, ...(corpo && { "Content-Type": "application/json" }) },
      body: corpo && JSON.stringify(corpo),
      cache: "no-store",
      signal: AbortSignal.timeout(ESPERA),
    });
    return resposta.ok ? { tipo: "ok", dados: (await resposta.json()) as T } : await falhaDaCentral(resposta, id);
  } catch {
    return { tipo: "fora" };
  }
}

/** Página e "sem permissão" perguntam a mesma coisa no mesmo pedido: a central responde uma vez. */
export const lerEu = cache(() => pede<Eu>("eu"));
export const lerHistorico = (pergunta: URLSearchParams) => pede<PaginaDoHistorico>(`historico?${pergunta}`);
export const lerCaminho = (linha: number) => pede<LinhaDoHistorico[]>(`historico/${linha}`);
export const sugerePessoas = (comeca: string) => pede<PessoaSugerida[]>(`historico/pessoas?${new URLSearchParams({ comeca })}`);
export const lerSolicitacoes = (pagina: number, semUso = false) => pede<PaginaDeSolicitacoes>(`solicitacoes?pagina=${pagina}`, { semUso });
export const resolveSolicitacao = (id: string, acao: Acao, motivo?: string) =>
  pede<{ situacao: string; mensagem: string }>(`solicitacoes/${id}/${acao}`, { metodo: "POST", corpo: motivo ? { motivo } : undefined });
export const lerBloqueios = (pagina: number) => pede<PaginaDeBloqueios>(`bloqueios?pagina=${pagina}`);
export const sugereAlvos = (tipo: string, comeca: string) => pede<AlvoSugerido[]>(`bloqueios/alvos?${new URLSearchParams({ tipo, comeca })}`);
export const bloqueia = (pedido: { tipo: string; alvo: string; motivo: string }) => pede<Feito>("bloqueios", { metodo: "POST", corpo: pedido });
export const desbloqueia = (id: string, motivo: string) => pede<Feito>(`bloqueios/${id}/desbloquear`, { metodo: "POST", corpo: { motivo } });
