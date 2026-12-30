import { bloqueia } from "@/lib/servidor/central";
import { atende } from "@/lib/servidor/pedido";

export async function POST(pedido: Request) {
  return atende(pedido, { campos: ["tipo", "alvo", "motivo"], faz: bloqueia });
}
