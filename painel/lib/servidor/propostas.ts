import type { ConteudoDasRegras } from "@/lib/regras";
import { propoeRegras, resolveProposta, type ComoFicou, type Lido } from "./central";
import { atende } from "./pedido";

/** O conteúdo vai como texto dentro do JSON, e cada aspa ocupa dois lugares. O limite de verdade, de 256 KB, é o da central. */
export const TAMANHO_DA_PROPOSTA = 512 * 1024;

const lido = (texto: string): unknown => {
  try {
    return JSON.parse(texto);
  } catch {
    return undefined;
  }
};

/** Quem confere o conteúdo é a central. Aqui só se separa o que nem dá para mandar. */
export async function propoe({ partida, regras, motivo }: { partida: string; regras: string; motivo: string }): Promise<Lido<ComoFicou>> {
  const conteudo = lido(regras);
  if (!/^[1-9]\d{0,14}$/.test(partida) || typeof conteudo !== "object" || conteudo === null) {
    return { tipo: "recusado", codigo: 400, detalhe: "O que foi enviado não está no formato certo." };
  }
  return propoeRegras({ partida: Number(partida), regras: conteudo as ConteudoDasRegras, motivo });
}

/** Só negar tem motivo, e ele é opcional. */
export const resolve = (pedido: Request, id: string, acao: "aprovar" | "negar" | "retirar") =>
  atende(pedido, {
    id, campos: acao === "negar" ? ["motivo"] : [], naoAchou: "Proposta não encontrada.",
    faz: ({ motivo }: { motivo?: string }) => resolveProposta(id, acao, motivo),
  });
