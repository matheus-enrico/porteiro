import { sugerePessoas, type Falha } from "@/lib/servidor/central";

const CODIGOS: Record<Falha, number> = { "sem-sessao": 401, bloqueada: 403, "sem-permissao": 403, recusado: 400, "login-fora": 503, fora: 503 };

export async function GET(pedido: Request) {
  const lido = await sugerePessoas(new URL(pedido.url).searchParams.get("comeca") ?? "");
  if (lido.tipo !== "ok") return Response.json({ erro: lido.tipo }, { status: CODIGOS[lido.tipo] });
  return Response.json(lido.dados.map(({ pessoa, nome, equipe }) => ({ pessoa, nome, equipe })), { headers: { "Cache-Control": "no-store" } });
}
