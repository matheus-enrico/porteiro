import { paginaDe } from "@/lib/aprovacoes";
import { texto, type Pergunta } from "@/lib/historico";

/** O gasto de uma pessoa num dia. `estimado`: alguma chamada ainda conta pela reserva. */
export type Gasto = { dia: string; pessoa: string; nome: string; equipe: string | null; chamadas: number; tokens: number; estimado: boolean };
/** `teto` é por pessoa e por dia. `hoje` soma todas as pessoas. */
export type PaginaDeGastos = { linhas: Gasto[]; mais: boolean; teto: number; hoje: { tokens: number; pessoas: number }; fuso: string };
export type FiltrosDosGastos = { dias: number; pessoa: string; pagina: number };

const DIAS = 7;
const CEM = 100;
const PERTO_DO_TETO = 80;
/** Aqui conta o dia do calendário, e não 24 horas: é assim que o teto recomeça. */
export const PERIODOS_DOS_GASTOS = [
  { valor: "7", nome: "Últimos 7 dias" },
  { valor: "1", nome: "Hoje" },
  { valor: "30", nome: "Últimos 30 dias" },
  { valor: "365", nome: "Último ano" },
];

export const filtrosDosGastos = ({ dias, pessoa, pagina }: Pergunta): FiltrosDosGastos => ({
  dias: PERIODOS_DOS_GASTOS.some((p) => p.valor === dias) ? Number(dias) : DIAS,
  pessoa: texto(pessoa),
  pagina: paginaDe(pagina),
});

const escreve = (pares: Record<string, string | number>) =>
  new URLSearchParams(Object.entries(pares).filter(([, valor]) => valor).map(([nome, valor]) => [nome, String(valor)]));

export const perguntaDosGastos = (f: FiltrosDosGastos) => escreve(f);

/** Mudar de filtro volta à primeira página. */
export function enderecoDosGastos(filtros: FiltrosDosGastos, muda: Partial<FiltrosDosGastos> = {}) {
  const f = { ...filtros, pagina: 1, ...muda };
  const pergunta = escreve({ dias: f.dias === DIAS ? "" : f.dias, pessoa: f.pessoa, pagina: f.pagina === 1 ? "" : f.pagina }).toString();
  return pergunta ? `/gastos?${pergunta}` : "/gastos";
}

/** Quanto do teto foi usado: em palavras e em tamanho de linha. Nunca arredonda para cima: 99,9% ainda não é tudo. */
export function doTeto(tokens: number, teto: number) {
  const parte = teto > 0 ? (tokens * CEM) / teto : tokens && CEM;
  const escrito = parte > 0 && parte < 1 ? "menos de 1%" : `${Math.floor(parte)}%`;
  return { escrito, parte: Math.min(CEM, parte), perto: parte >= PERTO_DO_TETO };
}

export const diaEscrito = (dia: string) => dia.split("-").reverse().join("/");
