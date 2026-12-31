import { atende } from "@/lib/servidor/pedido";
import { propoe, TAMANHO_DA_PROPOSTA } from "@/lib/servidor/propostas";

export async function POST(pedido: Request) {
  return atende(pedido, { campos: ["partida", "regras", "motivo"], maximo: TAMANHO_DA_PROPOSTA, faz: propoe });
}
