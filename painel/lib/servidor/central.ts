import { cache } from "react";
import type { Acao, PaginaDeSolicitacoes } from "@/lib/aprovacoes";
import type { GastoDeHoje } from "@/lib/assistente";
import type { AlvoSugerido, PaginaDeBloqueios } from "@/lib/bloqueios";
import type { PaginaDeGastos } from "@/lib/gastos";
import type { Eu, LinhaDoHistorico, Mudanca, PaginaDoHistorico, PessoaSugerida } from "@/lib/historico";
import type { PaginaDeVersoes, RegrasDaTela } from "@/lib/regras";
import { pede as pedeA, type Destino, type Opcoes } from "./chamada";

export type { Falha, Lido, Recusa } from "./chamada";

type Feito = { id: string; mensagem: string };

const CENTRAL: Destino = { endereco: () => `${process.env.URL_CENTRAL}/api`, cliente: "painel", cracha: (sessao) => sessao, folga: 30_000 };
const pede = <T>(caminho: string, opcoes?: Opcoes) => pedeA<T>(CENTRAL, caminho, opcoes);

/** Página e "sem permissão" perguntam a mesma coisa no mesmo pedido: a central responde uma vez. */
export const lerEu = cache(() => pede<Eu>("eu"));
export const lerHistorico = (pergunta: URLSearchParams) => pede<PaginaDoHistorico>(`historico?${pergunta}`);
export const lerCaminho = (linha: number) => pede<LinhaDoHistorico[]>(`historico/${linha}`);
export const sugerePessoas = (comeca: string) => pede<PessoaSugerida[]>(`historico/pessoas?${new URLSearchParams({ comeca })}`);
export const lerSolicitacoes = (pagina: number, semUso = false) => pede<PaginaDeSolicitacoes>(`solicitacoes?pagina=${pagina}`, { semUso });
export const resolveSolicitacao = (id: string, acao: Acao, motivo?: string) =>
  pede<{ situacao: string; mensagem: string }>(`solicitacoes/${id}/${acao}`, { metodo: "POST", corpo: motivo ? { motivo } : undefined });
export const lerBloqueios = (pagina: number) => pede<PaginaDeBloqueios>(`bloqueios?pagina=${pagina}`);
export const sugereAlvos = (tipo: string, comeca: string) => pede<AlvoSugerido[]>(`bloqueios/alvos?${new URLSearchParams({ tipo, comeca })}`);
export const bloqueia = (pedido: { tipo: string; alvo: string; motivo: string }) => pede<Feito>("bloqueios", { metodo: "POST", corpo: pedido });
export const desbloqueia = (id: string, motivo: string) => pede<Feito>(`bloqueios/${id}/desbloquear`, { metodo: "POST", corpo: { motivo } });
/** Quem não tem a tela do assistente é recusado aqui, pela central. */
export const lerGastoDeHoje = (semUso = false) => pede<GastoDeHoje>("gastos/hoje", { semUso });
export const lerGastos = (pergunta: URLSearchParams) => pede<PaginaDeGastos>(`gastos?${pergunta}`);
export const sugereQuemGastou = (comeca: string) => pede<PessoaSugerida[]>(`gastos/pessoas?${new URLSearchParams({ comeca })}`);
export const lerRegras = () => pede<RegrasDaTela>("regras");
export const lerVersoes = (pagina: number) => pede<PaginaDeVersoes>(`regras/versoes?pagina=${pagina}`);
export type ComoFicou = { id: string; situacao: string; mensagem: string; mudancas: Mudanca[] };
/**
 * `regras` é um texto JSON já conferido, e vai como foi escrito. Lido e escrito de novo aqui, o campo repetido sumiria e o número seria
 * arredondado antes de a central os ver.
 */
export const propoeRegras = ({ partida, regras, motivo }: { partida: number; regras: string; motivo: string }) =>
  pede<ComoFicou>("regras/propostas", { metodo: "POST", corpo: `{"partida":${partida},"regras":${regras},"motivo":${JSON.stringify(motivo)}}` });
export const resolveProposta = (id: string, acao: "aprovar" | "negar" | "retirar", motivo?: string) =>
  pede<ComoFicou>(`regras/propostas/${id}/${acao}`, { metodo: "POST", corpo: motivo ? { motivo } : undefined });
