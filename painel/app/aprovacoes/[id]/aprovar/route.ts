import { resolve } from "@/lib/servidor/resolver";

export async function POST(pedido: Request, { params }: { params: Promise<{ id: string }> }) {
  return resolve(pedido, (await params).id, "aprovar");
}
