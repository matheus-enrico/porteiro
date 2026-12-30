import { sugerePessoas } from "@/lib/servidor/central";
import { falhou } from "@/lib/servidor/recusa";

export async function GET(pedido: Request) {
  const lido = await sugerePessoas(new URL(pedido.url).searchParams.get("comeca") ?? "");
  if (lido.tipo !== "ok") return falhou(lido);
  return Response.json(lido.dados.map(({ pessoa, nome, equipe }) => ({ pessoa, nome, equipe })), { headers: { "Cache-Control": "no-store" } });
}
