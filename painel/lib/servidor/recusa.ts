import { forbidden, redirect } from "next/navigation";
import type { Falha, Recusa } from "./chamada";

const CODIGOS: Record<Falha, number> = { "sem-sessao": 401, "sem-cracha": 401, bloqueada: 403, "sem-permissao": 403, recusado: 400, "login-fora": 503, fora: 503 };

/** A central decidiu que esta pessoa não vê a tela: não há o que montar. */
export function recusa(tipo: Falha) {
  if (tipo === "sem-sessao") redirect("/");
  if (tipo === "bloqueada") redirect("/?acesso=bloqueado");
  if (tipo === "sem-permissao") forbidden();
}

export const fraseDaFalha = (tipo: Falha) => (tipo === "login-fora" ? "Login fora do ar" : "Sistema fora do ar, tente de novo");

/** A mesma recusa, para o código que roda no navegador. */
export const falhou = ({ tipo, codigo, detalhe, campo, problema }: Recusa) =>
  Response.json({ erro: tipo, mensagem: detalhe ?? fraseDaFalha(tipo), campo, problema }, { status: codigo ?? CODIGOS[tipo], headers: { "Cache-Control": "no-store" } });
