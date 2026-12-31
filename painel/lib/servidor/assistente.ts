import type { Conversa, Mensagem } from "@/lib/assistente";
import { pede as pedeA, type Destino, type Opcoes } from "./chamada";
import { donoDe, LoginForaDoAr, troca } from "./keycloak";
import { vaiPara } from "./respostas";
import { cookieDaSessao, encerra, type Sessao } from "./sessoes";

/** O assistente leva no máximo 60 segundos numa mensagem. */
const ESPERA_DA_MENSAGEM = 65_000;

/** A folga é maior do que a mensagem mais demorada: ela nunca fica sem crachá no meio. */
const ASSISTENTE: Destino = {
  endereco: () => process.env.URL_ASSISTENTE ?? "",
  cliente: "assistente",
  cracha: (sessao) => sessao.assistente,
  folga: 90_000,
  foraDoAr: "Assistente fora do ar, tente de novo",
};
const pede = <T>(caminho: string, opcoes?: Opcoes) => pedeA<T>(ASSISTENTE, caminho, opcoes);

export const lerConversa = (semUso = false) => pede<Conversa>("conversa", { semUso });
export const mandaMensagem = (nova: { id: string; texto: string }) =>
  pede<{ mensagem: Mensagem; demonstracao: boolean | null }>("conversa/mensagens", { metodo: "POST", corpo: nova, espera: ESPERA_DA_MENSAGEM });
export const limpaConversa = () => pede<undefined>("conversa/limpar", { metodo: "POST" });

export const TELA = "/assistente";
export const LOGIN_FORA = `${TELA}?login=fora`;

function pedeOutroLogin(id: string, porque: "recusado" | "outra") {
  encerra(id);
  return vaiPara(`/?login=${porque}`, cookieDaSessao(""));
}

/** A volta do Keycloak com o crachá do assistente. Só vale se for da mesma pessoa que está no painel. */
export async function chegaOCracha(id: string, sessao: Sessao, pergunta: URLSearchParams) {
  // Outra aba já o trouxe.
  if (sessao.assistente) return vaiPara(TELA);
  const { pedindo } = sessao;
  if (!pedindo || pergunta.get("state") !== pedindo.state) return vaiPara("/?login=recusado");
  const codigo = pergunta.get("code");
  // Sem código, o login do Keycloak acabou antes do daqui.
  if (!codigo) return pedeOutroLogin(id, "recusado");
  try {
    const crachas = await troca(codigo, pedindo.prova, "assistente");
    const dono = donoDe(crachas);
    if (!dono || dono !== donoDe(sessao.crachas)) return pedeOutroLogin(id, "outra");
    sessao.assistente = { crachas };
    sessao.pedindo = undefined;
    return vaiPara(TELA);
  } catch (erro) {
    return erro instanceof LoginForaDoAr ? vaiPara(LOGIN_FORA) : pedeOutroLogin(id, "recusado");
  }
}
