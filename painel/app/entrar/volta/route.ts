import { LoginForaDoAr, troca } from "@/lib/servidor/keycloak";
import { abre, cookieDaSessao, idDoCookie, terminaLogin } from "@/lib/servidor/sessoes";
import { vaiPara } from "@/lib/servidor/respostas";

export async function GET(pedido: Request) {
  const pergunta = new URL(pedido.url).searchParams;
  const login = terminaLogin(await idDoCookie());
  const codigo = pergunta.get("code");
  if (!login || !codigo || pergunta.get("state") !== login.state) return vaiPara("/?login=recusado");
  try {
    // Um id novo: quem tivesse plantado o de antes no navegador ficaria de fora.
    return vaiPara("/", cookieDaSessao(abre(await troca(codigo, login.prova))));
  } catch (erro) {
    return vaiPara(erro instanceof LoginForaDoAr ? "/?login=fora" : "/?login=recusado");
  }
}
