import { LOGIN_FORA, TELA } from "@/lib/servidor/assistente";
import { confereNoAr, enderecoDoLogin } from "@/lib/servidor/keycloak";
import { vaiPara } from "@/lib/servidor/respostas";
import { idDoCookie, segredo, usa } from "@/lib/servidor/sessoes";

/** Busca no Keycloak o crachá com que o painel fala com o assistente. A pessoa já entrou: não vê tela nenhuma. */
export async function GET() {
  const sessao = usa(await idDoCookie());
  if (!sessao) return vaiPara("/");
  if (sessao.assistente) return vaiPara(TELA);
  try {
    await confereNoAr();
  } catch {
    return vaiPara(LOGIN_FORA);
  }
  // Duas abas abertas juntas dividem o mesmo pedido: senão, a volta da primeira seria recusada.
  sessao.pedindo ??= { state: segredo(), prova: segredo() };
  return vaiPara(enderecoDoLogin(sessao.pedindo.state, sessao.pedindo.prova, "assistente"));
}
