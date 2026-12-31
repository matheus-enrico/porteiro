import type { Lido } from "./chamada";
import { falhou } from "./recusa";
import { mesmoSite, responde } from "./respostas";

const UUID = /^[\da-f]{8}(-[\da-f]{4}){3}-[\da-f]{12}$/i;
const CORPO_MAXIMO = 64 * 1024;

const nao = (mensagem: string, status: number) => Response.json({ erro: "recusado", mensagem }, { status });

/** Lê só até o limite: o tamanho escrito no cabeçalho pode faltar ou mentir. Nulo quando passa dele. */
async function corpoCurto(pedido: Request, maximo: number) {
  const partes: Uint8Array[] = [];
  let tamanho = 0;
  const leitor = pedido.body?.getReader();
  for (let parte = await leitor?.read(); parte?.value; parte = await leitor?.read()) {
    tamanho += parte.value.length;
    if (tamanho > maximo) {
      await leitor?.cancel();
      return null;
    }
    partes.push(parte.value);
  }
  return Buffer.concat(partes).toString("utf8");
}

/** Os campos pedidos, todos texto. O que falta vira vazio, e corpo vazio vale. Nulo quando o que veio não é o formato combinado. */
function camposDe<Nome extends string>(corpo: string, nomes: Nome[]) {
  try {
    const lido: unknown = corpo ? JSON.parse(corpo) : {};
    if (typeof lido !== "object" || lido === null || Array.isArray(lido)) return null;
    const campos = nomes.map((nome) => [nome, (lido as Record<string, unknown>)[nome] ?? ""] as const);
    return campos.every(([, valor]) => typeof valor === "string") ? (Object.fromEntries(campos) as Record<Nome, string>) : null;
  } catch {
    return null;
  }
}

type Formato<Nome extends string> = { id?: string; campos: Nome[]; naoAchou?: string; maximo?: number };
type Pedido<Nome extends string> = Formato<Nome> & { faz: (campos: Record<Nome, string>) => Promise<Lido<{ mensagem: string }>> };

/** Os campos, ou a recusa. A origem é conferida antes de tudo: outro site não usa a sessão aberta aqui. */
export async function leCampos<Nome extends string>(pedido: Request, { id, campos, naoAchou = "Não encontrado.", maximo = CORPO_MAXIMO }: Formato<Nome>) {
  if (!mesmoSite(pedido)) return nao("Este pedido veio de outro site.", 403);
  if (id !== undefined && !UUID.test(id)) return nao(naoAchou, 404);
  const corpo = await corpoCurto(pedido, maximo);
  if (corpo === null) return nao("O texto é grande demais.", 413);
  return camposDe(corpo, campos) ?? nao("O que foi enviado não está no formato certo.", 400);
}

/** O caminho de tudo o que muda algo pelo painel. */
export async function atende<Nome extends string>(pedido: Request, { faz, ...formato }: Pedido<Nome>) {
  const lidos = await leCampos(pedido, formato);
  if (lidos instanceof Response) return lidos;
  const lido = await faz(lidos);
  return lido.tipo === "ok" ? responde({ mensagem: lido.dados.mensagem }) : falhou(lido);
}
