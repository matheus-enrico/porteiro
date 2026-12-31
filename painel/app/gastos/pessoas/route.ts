import { sugereQuemGastou } from "@/lib/servidor/central";
import { sugestoes } from "@/lib/servidor/pessoas";

export const GET = (pedido: Request) => sugestoes(pedido, sugereQuemGastou);
