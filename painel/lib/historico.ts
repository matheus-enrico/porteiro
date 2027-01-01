export type Eu = { pessoa: string; nome: string; equipe: string | null; telas: string[]; aviso: string | null };

/** Um campo das regras que mudou. Sem `de`, é o que entrou; sem `para`, o que saiu. */
export type Mudanca = { campo: string; de: string | null; para: string | null; sentido: string };

export type LinhaDoHistorico = {
  id: number;
  chamada: string;
  solicitacao: string | null;
  quando: string;
  pessoa: string | null;
  nome: string | null;
  equipe: string | null;
  ia: string | null;
  ferramenta: string | null;
  /** `motivo_da_proposta` é o texto de quem propôs mudar as regras. */
  parametros: { pedido?: string; valor?: string; motivo?: string; id?: string; proposta?: string; proposta_por?: string; motivo_da_proposta?: string };
  evento: string;
  motivo: string;
  versaoRegras: string;
  quantidade: number;
  resultadoDesconhecido: boolean;
  /** Vazia fora dos eventos das regras. */
  mudancas: Mudanca[];
};

export type PaginaDoHistorico = {
  linhas: LinhaDoHistorico[];
  maisNovas: boolean;
  maisAntigas: boolean;
  ias: string[];
  ferramentas: string[];
  fuso: string;
};

export type PessoaSugerida = { pessoa: string; nome: string; equipe: string | null };

const EVENTOS: Record<string, { nome: string; cor: string }> = {
  permitido: { nome: "Permitido", cor: "" },
  negado: { nome: "Negado", cor: "nao" },
  aguardando: { nome: "Aguardando", cor: "espera" },
  aprovado: { nome: "Aprovado", cor: "sim" },
  vencido: { nome: "Vencido", cor: "" },
  cancelado: { nome: "Cancelado", cor: "nao" },
  concluido: { nome: "Concluído", cor: "sim" },
  falhou: { nome: "Falhou", cor: "nao" },
  bloqueado: { nome: "Bloqueado", cor: "nao" },
  desbloqueado: { nome: "Desbloqueado", cor: "" },
  regras_propostas: { nome: "Regras propostas", cor: "espera" },
  regras_mudadas: { nome: "Regras mudadas", cor: "sim" },
  regras_negadas: { nome: "Regras negadas", cor: "nao" },
  regras_canceladas: { nome: "Regras canceladas", cor: "nao" },
};
const EQUIPES: Record<string, string> = { gerencia: "gerência", direcao: "direção", seguranca: "segurança" };
const IAS: Record<string, string> = { "claude-code": "Claude Code", codex: "Codex", assistente: "Assistente", painel: "Painel" };

/** O nome pode vir do endereço: "toString" existe em qualquer objeto, mas não está na tabela. */
export const naTabela = <T>(tabela: Record<string, T>, nome: string) => (Object.hasOwn(tabela, nome) ? tabela[nome] : undefined);

export const DECISOES = Object.entries(EVENTOS).map(([valor, { nome }]) => ({ valor, nome }));
export const PERIODOS = [
  { valor: "7", nome: "Últimos 7 dias" },
  { valor: "1", nome: "Últimas 24 horas" },
  { valor: "30", nome: "Últimos 30 dias" },
  { valor: "365", nome: "Último ano" },
];

export const decisao = (evento: string) => naTabela(EVENTOS, evento) ?? { nome: evento, cor: "" };
export const nomeDaEquipe = (equipe: string) => naTabela(EQUIPES, equipe) ?? equipe;
/** Para comparar o que a pessoa escreve: "gerencia" é "gerência", e "claude-code" é "Claude Code". */
export const semEnfeite = (texto: string) => texto.normalize("NFD").replace(/\p{M}/gu, "").toLowerCase().replace(/[ _-]+/g, " ");
/** O inverso: quem escreve "Claude Code" ou "gerência" fala da que já existe. */
const codigoEm = (tabela: Record<string, string>, escrito: string) =>
  Object.entries(tabela).find(([, nome]) => semEnfeite(nome) === semEnfeite(escrito))?.[0] ?? escrito;
export const codigoDaEquipe = (escrito: string) => codigoEm(EQUIPES, escrito);
export const codigoDaIa = (escrito: string) => codigoEm(IAS, escrito);
export const nomeDaIa = (ia: string) => naTabela(IAS, ia) ?? ia;

/** Só rearruma o texto, sem fazer conta. O que a IA mandou errado aparece como veio. */
export function dinheiro(valor: string) {
  const partes = /^(\d+)(?:\.(\d{1,2}))?$/.exec(valor);
  if (!partes) return valor;
  return `${partes[1].replace(/\B(?=(\d{3})+$)/g, ".")},${(partes[2] ?? "").padEnd(2, "0")} €`;
}

export function hora(quando: string, fuso: string) {
  const formato = new Intl.DateTimeFormat("pt-BR", {
    timeZone: fuso, year: "numeric", month: "2-digit", day: "2-digit", hour: "2-digit", minute: "2-digit", second: "2-digit", hourCycle: "h23",
  });
  const p = Object.fromEntries(formato.formatToParts(new Date(quando)).map((parte) => [parte.type, parte.value]));
  return { dia: `${p.day}/${p.month}`, ano: p.year, minuto: `${p.hour}:${p.minute}`, segundo: `${p.hour}:${p.minute}:${p.second}` };
}

/** Quem fez. Sem ninguém, a mudança das regras veio do arquivo, e o resto é crachá recusado. */
export const quemFez = ({ nome, evento }: LinhaDoHistorico) => nome ?? (evento.startsWith("regras_") ? "Pelo arquivo" : "Sem crachá válido");

export function porque(linha: LinhaDoHistorico) {
  if (linha.resultadoDesconhecido) return "Resultado desconhecido";
  const motivo = linha.motivo.charAt(0).toUpperCase() + linha.motivo.slice(1);
  return linha.quantidade > 1 ? `${motivo}, ${linha.quantidade} vezes neste minuto` : motivo;
}

export type Filtros = {
  dias: number;
  pessoa: string;
  ia: string;
  evento: string;
  ferramenta: string;
  pagina: number;
  antes?: number;
  depois?: number;
  linha?: number;
};
export type Pergunta = Record<string, string | string[] | undefined>;

const TEXTO_MAXIMO = 100;
const DIAS = 7;

export const texto = (valor: Pergunta[string]) => (typeof valor === "string" && valor.length <= TEXTO_MAXIMO && !valor.includes("\0") ? valor : "");
const numero = (valor: Pergunta[string]) => (/^[1-9]\d{0,14}$/.test(texto(valor)) ? Number(valor) : undefined);

/** O endereço pode vir escrito à mão: o que não faz sentido é como se não estivesse lá. */
export function filtrosDe(pergunta: Pergunta): Filtros {
  const [antes, depois, linha] = [numero(pergunta.antes), numero(pergunta.depois), numero(pergunta.linha)];
  const evento = texto(pergunta.evento);
  return {
    dias: PERIODOS.some((p) => p.valor === pergunta.dias) ? Number(pergunta.dias) : DIAS,
    pessoa: texto(pergunta.pessoa),
    ia: texto(pergunta.ia),
    evento: naTabela(EVENTOS, evento) ? evento : "",
    ferramenta: texto(pergunta.ferramenta),
    pagina: numero(pergunta.pagina) ?? 1,
    ...(antes && { antes }),
    ...(depois && !antes && { depois }),
    ...(linha && { linha }),
  };
}

const escreve = (pares: [string, string | number | undefined][]) =>
  new URLSearchParams(pares.filter(([, valor]) => valor).map(([nome, valor]) => [nome, String(valor)]));
const comuns = (f: Filtros): [string, string | number | undefined][] => [
  ["pessoa", f.pessoa], ["ia", f.ia], ["evento", f.evento], ["ferramenta", f.ferramenta], ["antes", f.antes], ["depois", f.depois],
];

/** Mudar de filtro volta à primeira página, a não ser que se peça a mesma. */
export function endereco(filtros: Filtros, muda: Partial<Filtros>, mesmaPagina = false) {
  const lugar = mesmaPagina ? {} : { antes: undefined, depois: undefined, pagina: 1, linha: undefined };
  const f = { ...filtros, ...lugar, ...muda };
  const pergunta = escreve([["dias", f.dias === DIAS ? "" : f.dias], ...comuns(f), ["pagina", f.pagina === 1 ? "" : f.pagina], ["linha", f.linha]]).toString();
  return pergunta ? `/historico?${pergunta}` : "/historico";
}

export const perguntaDe = (f: Filtros) => escreve([["dias", f.dias], ...comuns(f)]);
