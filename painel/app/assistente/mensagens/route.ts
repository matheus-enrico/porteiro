import type { Respondida } from "@/lib/assistente";
import { mandaMensagem } from "@/lib/servidor/assistente";
import { lerGastoDeHoje } from "@/lib/servidor/central";
import { leCampos } from "@/lib/servidor/pedido";
import { falhou } from "@/lib/servidor/recusa";
import { responde } from "@/lib/servidor/respostas";

export async function POST(pedido: Request) {
  const nova = await leCampos(pedido, { campos: ["id", "texto"] });
  if (nova instanceof Response) return nova;
  const lido = await mandaMensagem(nova);
  if (lido.tipo !== "ok") return falhou(lido);
  const { mensagem, demonstracao } = lido.dados;
  // Bloqueada no meio, a pessoa ainda precisa ver o que foi feito: perguntar o gasto agora acabaria com a sessão dela.
  const hoje = mensagem.aviso?.tipo === "pessoa_bloqueada" ? undefined : await lerGastoDeHoje();
  return responde({ respondida: mensagem, demonstracao, hoje: hoje?.tipo === "ok" ? hoje.dados : null } satisfies Respondida);
}
