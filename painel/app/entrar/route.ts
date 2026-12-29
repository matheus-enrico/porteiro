import { confereNoAr, enderecoDoLogin } from "@/lib/servidor/keycloak";
import { comecaLogin, cookieDaSessao, idDoCookie, segredo, usa } from "@/lib/servidor/sessoes";
import { vaiPara } from "@/lib/servidor/respostas";

export async function GET() {
  if (usa(await idDoCookie())) return vaiPara("/");
  try {
    await confereNoAr();
  } catch {
    return vaiPara("/?login=fora");
  }
  const [state, prova] = [segredo(), segredo()];
  return vaiPara(enderecoDoLogin(state, prova), cookieDaSessao(comecaLogin({ state, prova })));
}
