import type { Acao } from "@/lib/aprovacoes";
import { resolveSolicitacao } from "./central";
import { falhou } from "./recusa";
import { mesmoSite } from "./respostas";

const UUID = /^[\da-f]{8}(-[\da-f]{4}){3}-[\da-f]{12}$/i;
const CORPO_MAXIMO = 64 * 1024;

const nao = (mensagem: string, status: number) => Response.json({ erro: "recusado", mensagem }, { status });

/** Lê só até o limite: o tamanho escrito no cabeçalho pode faltar ou mentir. Nulo quando passa dele. */
async function corpoCurto(pedido: Request) {
  const partes: Uint8Array[] = [];
  let tamanho = 0;
  const leitor = pedido.body?.getReader();
  for (let parte = await leitor?.read(); parte?.value; parte = await leitor?.read()) {
    tamanho += parte.value.length;
    if (tamanho > CORPO_MAXIMO) {
      await leitor?.cancel();
      return null;
    }
    partes.push(parte.value);
  }
  return Buffer.concat(partes).toString("utf8");
}

/** O motivo é opcional: corpo vazio vale. Nulo quando o que veio não é o formato combinado. */
function motivoDe(corpo: string): string | null {
  if (!corpo) return "";
  try {
    const { motivo = "" } = JSON.parse(corpo);
    return typeof motivo === "string" ? motivo : null;
  } catch {
    return null;
  }
}

/** O caminho de aprovar e de negar. A origem é conferida antes de tudo: outro site não usa a sessão aberta aqui. */
export async function resolve(pedido: Request, id: string, acao: Acao) {
  if (!mesmoSite(pedido)) return nao("Este pedido veio de outro site.", 403);
  if (!UUID.test(id)) return nao("Solicitação não encontrada.", 404);
  const corpo = await corpoCurto(pedido);
  if (corpo === null) return nao("O texto é grande demais.", 413);
  const motivo = acao === "negar" ? motivoDe(corpo) : "";
  if (motivo === null) return nao("O motivo não está no formato certo.", 400);
  const lido = await resolveSolicitacao(id, acao, motivo);
  return lido.tipo === "ok" ? Response.json({ mensagem: lido.dados.mensagem }, { headers: { "Cache-Control": "no-store" } }) : falhou(lido);
}
