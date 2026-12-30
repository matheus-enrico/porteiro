import { paginaDe } from "@/lib/aprovacoes";
import { lerSolicitacoes } from "@/lib/servidor/central";
import { falhou } from "@/lib/servidor/recusa";

/** A tela pergunta sozinha, de tempo em tempo: não é a pessoa usando. */
export async function GET(pedido: Request) {
  const lido = await lerSolicitacoes(paginaDe(new URL(pedido.url).searchParams.get("pagina")), true);
  return lido.tipo === "ok" ? Response.json(lido.dados, { headers: { "Cache-Control": "no-store" } }) : falhou(lido);
}
