import { sugereAlvos } from "@/lib/servidor/central";
import { falhou } from "@/lib/servidor/recusa";

export async function GET(pedido: Request) {
  const pergunta = new URL(pedido.url).searchParams;
  const lido = await sugereAlvos(pergunta.get("tipo") ?? "", pergunta.get("comeca") ?? "");
  if (lido.tipo !== "ok") return falhou(lido);
  return Response.json(lido.dados.map(({ alvo, nome, equipe }) => ({ alvo, nome, equipe })), { headers: { "Cache-Control": "no-store" } });
}
