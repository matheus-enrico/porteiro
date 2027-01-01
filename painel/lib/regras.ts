import { milhares } from "@/lib/assistente";
import { dinheiro, hora, naTabela, nomeDaEquipe, nomeDaIa, type Mudanca } from "@/lib/historico";
import { telasDe } from "@/lib/telas";

export type Acao = "consultar_pedido" | "reembolsar_pedido" | "ver_solicitacao";
export type ComIas = { ias: string[] };
export type Reembolso = ComIas & { valor_direto: string; valor_com_aprovacao: string; aprovadores: string };
export type Equipe = { consultar_pedido?: ComIas; reembolsar_pedido?: Reembolso; ver_solicitacao?: ComIas };

/** O conteúdo das regras, com os nomes do arquivo. Numa proposta, o número vai como a pessoa o escreveu: quem diz se vale é a central. */
export type ConteudoDasRegras = {
  fuso: string;
  prazo_da_solicitacao_minutos: number | string;
  chamadas_por_minuto: number | string;
  reembolso_direto_por_dia: string;
  gastos: { tokens_por_pessoa_por_dia: number | string };
  telas: Record<string, string[]>;
  aprovadores_das_regras: string[];
  equipes: Record<string, Equipe>;
};

/** `propostaPor` e `aprovadaPor` são nulos quando a mudança veio do arquivo. O motivo é o texto de quem propôs. */
export type Versao = {
  numero: number;
  resumo: string;
  origem: string;
  propostaPor: string | null;
  aprovadaPor: string | null;
  motivo: string;
  mudancas: Mudanca[];
  desde: string;
};
export type PaginaDeVersoes = { versoes: Versao[]; mais: boolean; fuso: string };
/** O que muda foi calculado pela central, e não por quem propôs. */
export type Proposta = { id: string; pessoa: string; nome: string; equipe: string; motivo: string; mudancas: Mudanca[]; criadaEm: string };
export type RegrasDaTela = {
  versao: Versao;
  regras: ConteudoDasRegras;
  soPeloArquivo: string[];
  proposta: Proposta | null;
  pode: { propor: boolean; aprovar: boolean; negar: boolean; retirar: boolean };
  fuso: string;
};
/** O campo que a central recusou, com o nome do arquivo, e por quê. */
export type ErroDaProposta = { campo: string; problema: string };

type Limite = { campo: string; nome: string; unidade: string; dinheiro?: boolean; le: (r: ConteudoDasRegras) => string; frase: (valor: string) => string };

const inteiro = (valor: string) => (/^\d+$/.test(valor) ? milhares(BigInt(valor).toString()) : valor);

export const LIMITES: Limite[] = [
  {
    campo: "reembolso_direto_por_dia", nome: "Reembolso direto por pessoa por dia", unidade: "€", dinheiro: true, le: (r) => r.reembolso_direto_por_dia,
    frase: (v) => `Cada pessoa reembolsa direto até ${v} por dia. Acima disso, vai para aprovação.`,
  },
  {
    campo: "prazo_da_solicitacao_minutos", nome: "Prazo da solicitação", unidade: "minutos", le: (r) => String(r.prazo_da_solicitacao_minutos),
    frase: (v) => `Uma solicitação espera aprovação por ${v}.`,
  },
  {
    campo: "chamadas_por_minuto", nome: "Chamadas por minuto, por pessoa e por IA", unidade: "", le: (r) => String(r.chamadas_por_minuto),
    frase: (v) => `Cada pessoa faz até ${v} chamadas por minuto com cada IA.`,
  },
  {
    campo: "gastos.tokens_por_pessoa_por_dia", nome: "Tokens do modelo por pessoa por dia", unidade: "", le: (r) => String(r.gastos.tokens_por_pessoa_por_dia),
    frase: (v) => `Cada pessoa gasta até ${v} tokens por dia com o assistente.`,
  },
];

/** O valor de um limite, com a unidade. */
export function valorDoLimite({ dinheiro: emEuros, unidade }: Limite, valor: string) {
  if (emEuros) return dinheiro(valor);
  if (unidade === "minutos" && valor === "1") return "1 minuto";
  return unidade ? `${inteiro(valor)} ${unidade}` : inteiro(valor);
}

export const ACOES: { acao: Acao; verbo: string; faz: string }[] = [
  { acao: "consultar_pedido", verbo: "consultar pedidos", faz: "Consulta pedidos" },
  { acao: "reembolsar_pedido", verbo: "reembolsar pedidos", faz: "Reembolsa pedidos" },
  { acao: "ver_solicitacao", verbo: "ver as próprias solicitações", faz: "Vê as próprias solicitações" },
];

/** As telas na ordem do cabeçalho, menos a de regras, que só muda pelo arquivo. */
export const TELAS_QUE_MUDAM = telasDe(["aprovacoes", "historico", "bloqueios", "assistente", "gastos"]);

export function lista(nomes: string[]) {
  if (nomes.length < 2) return nomes[0] ?? "ninguém";
  return `${nomes.slice(0, -1).join(", ")} e ${nomes.at(-1)}`;
}

const COM_ARTIGO = ["auditoria", "direcao", "gerencia", "seguranca"];
const daEquipe = (equipe: string) => (COM_ARTIGO.includes(equipe) ? `da ${nomeDaEquipe(equipe)}` : `da equipe ${nomeDaEquipe(equipe)}`);
const com = ({ ias }: ComIas) => `com ${lista(ias.map(nomeDaIa))}`;

export function frasesDaEquipe({ consultar_pedido: consulta, reembolsar_pedido: reembolso, ver_solicitacao: ver }: Equipe) {
  const frases = [
    consulta && `Consulta pedidos ${com(consulta)}.`,
    reembolso && `Reembolsa até ${dinheiro(reembolso.valor_direto)} direto e até ${dinheiro(reembolso.valor_com_aprovacao)} com aprovação ${daEquipe(reembolso.aprovadores)}, ${com(reembolso)}.`,
    ver && `Vê as próprias solicitações ${com(ver)}.`,
  ].filter((f) => f !== undefined);
  return frases.length ? frases : ["Não faz nada pelas IAs."];
}

type EmPalavras = { nome: string; antes: string; depois: string };

/** Um nome que entra ou sai de uma lista. */
const entraOuSai = (nome: string, { de, para }: Mudanca, escreve: (nome: string) => string): EmPalavras =>
  ({ nome, antes: "", depois: para === null ? `sai ${escreve(de ?? "")}` : `entra ${escreve(para)}` });

const troca = (nome: string, { de, para }: Mudanca, escreve: (valor: string) => string): EmPalavras =>
  ({ nome, antes: de === null ? "não existia" : escreve(de), depois: para === null ? "deixa de existir" : escreve(para) });

const DO_REEMBOLSO: Record<string, { nome: string; escreve: (valor: string) => string }> = {
  valor_direto: { nome: "reembolso direto por pedido", escreve: dinheiro },
  valor_com_aprovacao: { nome: "reembolso com aprovação por pedido", escreve: dinheiro },
  aprovadores: { nome: "quem aprova os reembolsos", escreve: nomeDaEquipe },
};

const DE_ACAO = /^equipes\.(.+?)\.(consultar_pedido|reembolsar_pedido|ver_solicitacao)(?:\.(ias|valor_direto|valor_com_aprovacao|aprovadores))?$/;

/** O nome da equipe é livre, e pode imitar o de uma ação. O que separa os dois é o que a central escreveu nos valores. */
const ehEquipe = ({ campo, de, para, sentido }: Mudanca) =>
  campo.startsWith("equipes.") && !campo.endsWith(".aprovadores") && sentido === "muda" && ((de === null && para === "criada") || (de === "existia" && para === null));

function daAcao(mudanca: Mudanca): EmPalavras | undefined {
  const [, equipe, acao, parte] = DE_ACAO.exec(mudanca.campo) ?? [];
  if (!equipe) return undefined;
  const { verbo } = ACOES.find((a) => a.acao === acao)!;
  const dela = `Equipe ${nomeDaEquipe(equipe)}: `;
  if (parte === "ias") return entraOuSai(`${dela}IAs para ${verbo}`, mudanca, nomeDaIa);
  if (parte) return troca(dela + DO_REEMBOLSO[parte].nome, mudanca, DO_REEMBOLSO[parte].escreve);
  return mudanca.para === null ? { nome: dela + verbo, antes: "podia", depois: "deixa de poder" } : { nome: dela + verbo, antes: "não podia", depois: "pode" };
}

const DO_ARQUIVO: Record<string, string> = { fuso: "Fuso horário", aprovadores_das_regras: "Quem aprova as regras" };

/** Uma mudança como a tela a conta. O campo que o painel não conhece aparece como veio. */
export function emPalavras(mudanca: Mudanca): EmPalavras {
  const { campo, para } = mudanca;
  const limite = LIMITES.find((l) => l.campo === campo);
  if (limite) return troca(limite.nome, mudanca, (v) => valorDoLimite(limite, v));
  const [tela] = campo.startsWith("telas.") ? telasDe([campo.slice("telas.".length)]) : [];
  if (tela) return entraOuSai(`Quem abre a tela ${tela.nome}`, mudanca, nomeDaEquipe);
  if (ehEquipe(mudanca)) {
    const nome = `Equipe ${nomeDaEquipe(campo.slice("equipes.".length))}`;
    return para === null ? { nome, antes: "existia", depois: "apagada" } : { nome, antes: "não existia", depois: "criada" };
  }
  return daAcao(mudanca) ?? troca(naTabela(DO_ARQUIVO, campo) ?? campo, mudanca, (v) => v);
}

/** O nome de um campo recusado, para quem não o encontra na tela. */
export const nomeDoCampo = (campo: string) => (campo === "equipes" ? "Equipes" : emPalavras({ campo, de: "", para: "", sentido: "" }).nome);

export function problemaEscrito(problema: string) {
  const dito = problema.replace("valor_com_aprovacao", "o valor com aprovação").replace(" existe em equipes", " existe");
  return dito.charAt(0).toUpperCase() + dito.slice(1);
}

export function quando(instante: string, fuso: string) {
  const { dia, ano, minuto } = hora(instante, fuso);
  return `${dia}/${ano} às ${minuto}`;
}

export const enderecoDasRegras = (pagina: number) => (pagina > 1 ? `/regras?pagina=${pagina}` : "/regras");
