import { chegaOCracha } from "@/lib/servidor/assistente";
import { LoginForaDoAr, troca } from "@/lib/servidor/keycloak";
import { abre, cookieDaSessao, gastaLogin, idDoCookie, loginComecado, usa } from "@/lib/servidor/sessoes";
import { vaiPara } from "@/lib/servidor/respostas";

export async function GET(pedido: Request) {
  const pergunta = new URL(pedido.url).searchParams;
  const id = await idDoCookie();
  const sessao = usa(id);
  // Quem já entrou só volta do Keycloak com o crachá do assistente. O endereço é o mesmo dos dois logins.
  if (sessao) return chegaOCracha(id, sessao, pergunta);
  const login = loginComecado(id);
  const codigo = pergunta.get("code");
  if (!login || !codigo || pergunta.get("state") !== login.state) return vaiPara("/?login=recusado");
  try {
    const crachas = await troca(codigo, login.prova);
    if (!gastaLogin(login)) return vaiPara("/?login=recusado");
    // Um id novo: quem tivesse plantado o de antes no navegador ficaria de fora.
    return vaiPara("/", cookieDaSessao(abre(crachas)));
  } catch (erro) {
    return vaiPara(erro instanceof LoginForaDoAr ? "/?login=fora" : "/?login=recusado");
  }
}
