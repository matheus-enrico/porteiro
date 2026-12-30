export const FORA = "Sistema fora do ar, tente de novo";

/** Quem perdeu a sessão ou foi bloqueado não fica olhando uma tela que já não é dele. */
const SAIDAS: Record<string, string> = { "sem-sessao": "/", bloqueada: "/?acesso=bloqueado" };

export type Volta = { certo: boolean; saida?: string; frase: string; lido?: unknown };

const maiuscula = (frase: string) => frase.charAt(0).toUpperCase() + frase.slice(1);

/** A página, no navegador, fala com o painel. Sem resposta, ou com uma que não se lê, é como fora do ar. */
export async function pergunta(endereco: string, opcoes?: RequestInit): Promise<Volta> {
  try {
    const resposta = await fetch(endereco, opcoes);
    const lido = await resposta.json();
    return { certo: resposta.ok, saida: SAIDAS[lido.erro], frase: maiuscula(lido.mensagem ?? FORA), lido };
  } catch {
    return { certo: false, frase: FORA };
  }
}
