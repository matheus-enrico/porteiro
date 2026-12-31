import { limpaConversa } from "@/lib/servidor/assistente";
import { leCampos } from "@/lib/servidor/pedido";
import { falhou } from "@/lib/servidor/recusa";
import { responde } from "@/lib/servidor/respostas";

export async function POST(pedido: Request) {
  const nada = await leCampos(pedido, { campos: [] });
  if (nada instanceof Response) return nada;
  const lido = await limpaConversa();
  return lido.tipo === "ok" ? responde({ mensagem: "Conversa apagada." }) : falhou(lido);
}
