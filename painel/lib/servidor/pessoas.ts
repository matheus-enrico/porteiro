import type { PessoaSugerida } from "@/lib/historico";
import type { Lido } from "./chamada";
import { falhou } from "./recusa";
import { responde } from "./respostas";

/** As sugestões de um filtro de pessoa. Quem confere se a pessoa pode ver é a central. */
export async function sugestoes(pedido: Request, procura: (comeca: string) => Promise<Lido<PessoaSugerida[]>>) {
  const lido = await procura(new URL(pedido.url).searchParams.get("comeca") ?? "");
  if (lido.tipo !== "ok") return falhou(lido);
  return responde(lido.dados.map(({ pessoa, nome, equipe }) => ({ pessoa, nome, equipe })));
}
