import { resolve } from "@/lib/servidor/propostas";

export async function POST(pedido: Request, { params }: { params: Promise<{ id: string }> }) {
  return resolve(pedido, (await params).id, "retirar");
}
