import { hora, naTabela } from "@/lib/historico";

/** `textoDaIa` é o único campo que o Porteiro não conferiu. `encerradaEm` é nulo enquanto aguarda. */
export type Solicitacao = {
  id: string;
  pedido: number;
  valorDoPedido: string;
  valor: string;
  textoDaIa: string;
  porque: string;
  pessoa: string;
  nome: string;
  ia: string;
  situacao: string;
  criadaEm: string;
  venceEm: string;
  encerradaEm: string | null;
  resolvidaPor: string | null;
  nomeDeQuemResolveu: string | null;
};

/** `agora` é o relógio da central, e `aguardando` e `total` são de todas as abertas, e não só das desta página. */
export type PaginaDeSolicitacoes = { solicitacoes: Solicitacao[]; mais: boolean; aguardando: number; total: string; agora: string; fuso: string };

export type Acao = "aprovar" | "negar";

const MINUTO = 60_000;

/** Quanto falta, em palavras e em parte do prazo. Nulo quando já venceu. */
export function tempoQueResta({ criadaEm, venceEm }: Solicitacao, agora: number) {
  const falta = Date.parse(venceEm) - agora;
  if (falta <= 0) return null;
  const minutos = Math.ceil(falta / MINUTO);
  const curto = falta < MINUTO ? "menos de 1 min" : `${minutos} min`;
  const frase = falta < MINUTO ? "Vence em menos de 1 minuto" : `Vence em ${minutos} ${minutos === 1 ? "minuto" : "minutos"}`;
  return { frase, curto, parte: Math.min(100, Math.round((100 * falta) / (Date.parse(venceEm) - Date.parse(criadaEm)))) };
}

const FINS: Record<string, { nome: string; cor: string }> = {
  aprovada: { nome: "Aprovada", cor: "" },
  concluida: { nome: "Concluída", cor: "sim" },
  negada: { nome: "Negada", cor: "nao" },
  vencida: { nome: "Vencida", cor: "" },
  cancelada: { nome: "Cancelada", cor: "nao" },
};

function porQuem({ situacao, resolvidaPor, nomeDeQuemResolveu }: Solicitacao, eu: string) {
  const quem = resolvidaPor === eu ? "Você" : nomeDeQuemResolveu;
  if (situacao === "concluida") return quem ? `${quem} aprovou.` : "";
  if (situacao === "aprovada") return `${quem} aprovou. O pagamento ainda não foi confirmado.`;
  if (situacao !== "negada") return "Nada foi pago.";
  return `${quem ? `${quem} negou` : "As regras não deixaram aprovar"}. Nada foi pago.`;
}

/** Como a solicitação acabou, quando e por quem. O dia só aparece quando não é hoje. */
export function comoAcabou(s: Solicitacao, eu: string, agora: string, fuso: string) {
  const { nome, cor } = naTabela(FINS, s.situacao) ?? { nome: s.situacao, cor: "" };
  const { dia, minuto } = hora(s.encerradaEm ?? s.venceEm, fuso);
  return { cor, titulo: `${nome} às ${minuto}${dia === hora(agora, fuso).dia ? "" : ` de ${dia}`}.`, porQuem: porQuem(s, eu) };
}

/** O endereço pode vir escrito à mão: o que não faz sentido é a primeira página. */
export const paginaDe = (escrita: unknown) => (typeof escrita === "string" && /^[1-9]\d{0,3}$/.test(escrita) ? Number(escrita) : 1);
export const enderecoDaPagina = (pagina: number) => (pagina > 1 ? `/aprovacoes?pagina=${pagina}` : "/aprovacoes");
