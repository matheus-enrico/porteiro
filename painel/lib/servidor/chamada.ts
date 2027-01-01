import { LoginForaDoAr, LoginRecusado, renova, type Cliente } from "./keycloak";
import { encerra, idDoCookie, usa, type Guardado, type Sessao } from "./sessoes";

export type Falha = "sem-sessao" | "sem-cracha" | "bloqueada" | "sem-permissao" | "login-fora" | "fora" | "recusado";
/** `codigo` e `detalhe` são os de quem recusou, quando ele explicou. `campo` e `problema`, só quando ele diz qual campo está errado. */
export type Recusa = { tipo: Falha; codigo?: number; detalhe?: string; campo?: string; problema?: string };
export type Lido<T> = { tipo: "ok"; dados: T } | Recusa;
/** O corpo que já é texto JSON vai como está. */
export type Opcoes = { metodo?: "POST"; corpo?: object | string; semUso?: boolean; espera?: number };

/** Com quem o painel fala, e com qual dos crachás da pessoa. */
export type Destino = {
  endereco: () => string;
  cliente: Cliente;
  cracha: (sessao: Sessao) => Guardado | undefined;
  /** Renova antes de vencer, com esta sobra, em milissegundos: o crachá não pode acabar no caminho. */
  folga: number;
  /** O que dizer quando ele não responde e não explica. Sem isto, é o sistema todo que está fora do ar. */
  foraDoAr?: string;
};

const ESPERA = 5000;

/** Pedidos juntos esperam a mesma renovação: o Keycloak pode recusar a segunda. */
async function crachaValido(guardado: Guardado, { cliente, folga }: Destino) {
  if (guardado.crachas.venceEm - Date.now() > folga) return guardado.crachas.acesso;
  guardado.renovando ??= renova(guardado.crachas, cliente)
    .then((novos) => {
      guardado.crachas = novos;
    })
    .finally(() => {
      guardado.renovando = undefined;
    });
  await guardado.renovando;
  return guardado.crachas.acesso;
}

function falhaDoLogin(erro: unknown, id: string): Falha {
  if (erro instanceof LoginForaDoAr) return "login-fora";
  if (!(erro instanceof LoginRecusado)) throw erro;
  encerra(id);
  return "sem-sessao";
}

async function falhaDe(resposta: Response, id: string, foraDoAr?: string): Promise<Recusa> {
  if (resposta.status === 401) {
    encerra(id);
    return { tipo: "sem-sessao" };
  }
  const corpo = await resposta.json().catch(() => ({}));
  if (resposta.status >= 500) return { tipo: "fora", ...(foraDoAr && { detalhe: corpo.detail ?? foraDoAr }) };
  if (resposta.status !== 403) return { tipo: "recusado", codigo: resposta.status, detalhe: corpo.detail, ...(corpo.campo && { campo: corpo.campo, problema: corpo.problema }) };
  if (corpo.motivo !== "pessoa_bloqueada") return { tipo: "sem-permissao", detalhe: corpo.detail };
  encerra(id);
  return { tipo: "bloqueada" };
}

export async function pede<T>(destino: Destino, caminho: string, opcoes: Opcoes = {}): Promise<Lido<T>> {
  const id = await idDoCookie();
  const sessao = usa(id, !opcoes.semUso);
  if (!sessao) return { tipo: "sem-sessao" };
  const guardado = destino.cracha(sessao);
  if (!guardado) return { tipo: "sem-cracha", detalhe: "Abra a tela do assistente de novo." };
  let cracha: string;
  try {
    cracha = await crachaValido(guardado, destino);
  } catch (erro) {
    return { tipo: falhaDoLogin(erro, id) };
  }
  return manda<T>(destino, caminho, opcoes, cracha, id);
}

async function manda<T>(destino: Destino, caminho: string, { metodo, corpo, espera = ESPERA }: Opcoes, cracha: string, id: string): Promise<Lido<T>> {
  try {
    const resposta = await fetch(`${destino.endereco()}/${caminho}`, {
      method: metodo,
      headers: { Authorization: `Bearer ${cracha}`, ...(corpo && { "Content-Type": "application/json" }) },
      body: typeof corpo === "string" ? corpo : corpo && JSON.stringify(corpo),
      cache: "no-store",
      signal: AbortSignal.timeout(espera),
    });
    if (!resposta.ok) return await falhaDe(resposta, id, destino.foraDoAr);
    return { tipo: "ok", dados: (resposta.status === 204 ? undefined : await resposta.json()) as T };
  } catch {
    return { tipo: "fora", ...(destino.foraDoAr && { detalhe: destino.foraDoAr }) };
  }
}
