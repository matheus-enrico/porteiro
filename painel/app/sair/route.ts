import { encerraNoKeycloak } from "@/lib/servidor/keycloak";
import { mesmoSite, vaiPara } from "@/lib/servidor/respostas";
import { cookieDaSessao, encerra, idDoCookie } from "@/lib/servidor/sessoes";

export async function POST(pedido: Request) {
  if (!mesmoSite(pedido)) return Response.json({ erro: "Este pedido veio de outro site." }, { status: 403 });
  const sessao = encerra(await idDoCookie());
  if (sessao) {
    // Com o Keycloak parado, a sessão daqui já acabou, e a de lá vence sozinha.
    await encerraNoKeycloak(sessao.crachas).catch(() => undefined);
  }
  return vaiPara("/", cookieDaSessao(""));
}
