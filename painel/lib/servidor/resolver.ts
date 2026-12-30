import type { Acao } from "@/lib/aprovacoes";
import { resolveSolicitacao } from "./central";
import { atende } from "./pedido";

/** O caminho de aprovar e de negar. Só negar tem motivo, e ele é opcional. */
export const resolve = (pedido: Request, id: string, acao: Acao) =>
  atende(pedido, { id, campos: acao === "negar" ? ["motivo"] : [], naoAchou: "Solicitação não encontrada.", faz: ({ motivo }: { motivo?: string }) => resolveSolicitacao(id, acao, motivo) });
