import { desbloqueia } from "@/lib/servidor/central";
import { atende } from "@/lib/servidor/pedido";

export async function POST(pedido: Request, { params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  return atende(pedido, { id, campos: ["motivo"], naoAchou: "Bloqueio não encontrado.", faz: ({ motivo }) => desbloqueia(id, motivo) });
}
