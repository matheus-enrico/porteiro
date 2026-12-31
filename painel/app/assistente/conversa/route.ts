import type { Atualizada } from "@/lib/assistente";
import { lerConversa } from "@/lib/servidor/assistente";
import { lerGastoDeHoje } from "@/lib/servidor/central";
import { falhou } from "@/lib/servidor/recusa";
import { responde } from "@/lib/servidor/respostas";

/** A tela pergunta sozinha, ao voltar para a aba ou à espera de uma resposta: não é a pessoa usando. */
export async function GET() {
  const [conversa, hoje] = await Promise.all([lerConversa(true), lerGastoDeHoje(true)]);
  // Quem foi bloqueado, perdeu a tela ou acabou de perder a sessão não recebe a conversa, e lê o motivo que a central deu.
  if (hoje.tipo === "bloqueada" || hoje.tipo === "sem-permissao" || hoje.tipo === "sem-sessao") return falhou(hoje);
  if (conversa.tipo !== "ok") return falhou(conversa);
  return responde({ ...conversa.dados, hoje: hoje.tipo === "ok" ? hoje.dados : null } satisfies Atualizada);
}
