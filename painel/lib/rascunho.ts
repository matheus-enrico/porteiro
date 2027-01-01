import { milhares } from "@/lib/assistente";
import { dinheiro, type Mudanca } from "@/lib/historico";
import { ACOES, LIMITES, type ComIas, type ConteudoDasRegras, type Equipe, type Reembolso } from "@/lib/regras";

/** As regras enquanto a pessoa as muda. Os números ficam como ela os escreveu, com vírgula, até a hora de enviar. */
export type Rascunho = { limites: Record<string, string>; telas: Record<string, string[]>; equipes: Record<string, Equipe> };

const semEuro = (valor: string) => dinheiro(valor).replace(/ €$/, "");

const mudaReembolso = (equipes: Record<string, Equipe>, escreve: (valor: string) => string) =>
  Object.fromEntries(Object.entries(equipes).map(([nome, equipe]) => {
    const r = equipe.reembolsar_pedido;
    return [nome, r ? { ...equipe, reembolsar_pedido: { ...r, valor_direto: escreve(r.valor_direto), valor_com_aprovacao: escreve(r.valor_com_aprovacao) } } : equipe];
  }));

export const rascunhoDe = (regras: ConteudoDasRegras): Rascunho => ({
  limites: Object.fromEntries(LIMITES.map((l) => [l.campo, l.dinheiro ? semEuro(l.le(regras)) : milhares(Number(l.le(regras)))])),
  telas: regras.telas,
  equipes: mudaReembolso(regras.equipes, semEuro),
});

/**
 * "1.000,50" e "1000.5" são o mesmo valor. O ponto só separa milhares quando divide o número de três em três: "300.50" são trezentos euros,
 * e não trinta mil. "1,000" pode ser mil ou um: não se adivinha. O que não é número vai como está, para a central recusar e a pessoa ver o que escreveu.
 */
export function comoTexto(escrito: string, emEuros: boolean) {
  const junto = escrito.replace(/[\s€]/g, "");
  const semMilhar = /^\d{1,3}(\.\d{3})+(,\d*)?$/.test(junto) ? junto.replaceAll(".", "") : junto;
  const lido = /^\d+,(\d{1,2}|\d*[1-9])$/.test(semMilhar) ? semMilhar.replace(",", ".") : semMilhar;
  const partes = (emEuros ? /^0*(\d+)(?:\.(\d{1,2}))?$/ : /^0*(\d+)$/).exec(lido);
  if (!partes) return lido;
  return emEuros ? `${partes[1]}.${(partes[2] ?? "").padEnd(2, "0")}` : partes[1];
}

const emOrdem = (nomes: string[]) => [...new Set(nomes)].sort();
const iasEmOrdem = <T extends ComIas>(acao: T): T => ({ ...acao, ias: emOrdem(acao.ias) });

const equipeEmOrdem = (equipe: Equipe): Equipe =>
  Object.fromEntries(ACOES.flatMap(({ acao }) => (equipe[acao] ? [[acao, iasEmOrdem(equipe[acao])]] : [])));

/** O conteúdo inteiro, como a central o espera. O que só muda pelo arquivo vai como estava. */
export function aplica({ limites, telas, equipes }: Rascunho, atual: ConteudoDasRegras): ConteudoDasRegras {
  const limite = (campo: string, emEuros = false) => comoTexto(limites[campo], emEuros);
  const escritas = mudaReembolso(equipes, (v) => comoTexto(v, true));
  return {
    fuso: atual.fuso,
    prazo_da_solicitacao_minutos: limite("prazo_da_solicitacao_minutos"),
    chamadas_por_minuto: limite("chamadas_por_minuto"),
    reembolso_direto_por_dia: limite("reembolso_direto_por_dia", true),
    gastos: { tokens_por_pessoa_por_dia: limite("gastos.tokens_por_pessoa_por_dia") },
    telas: { ...Object.fromEntries(Object.entries(telas).map(([tela, quais]) => [tela, emOrdem(quais)])), regras: atual.telas.regras },
    aprovadores_das_regras: atual.aprovadores_das_regras,
    equipes: Object.fromEntries(Object.entries(escritas).map(([nome, equipe]) => [nome, equipeEmOrdem(equipe)])),
  };
}

/** Uma equipe apagada não pode continuar abrindo telas. */
export const semEquipe = ({ limites, telas, equipes }: Rascunho, qual: string): Rascunho => ({
  limites,
  telas: Object.fromEntries(Object.entries(telas).map(([tela, quais]) => [tela, quais.filter((e) => e !== qual)])),
  equipes: Object.fromEntries(Object.entries(equipes).filter(([nome]) => nome !== qual)),
});

const [LIBERA, RESTRINGE, MUDA] = ["libera mais", "restringe", "muda"];

/** Sem valor, a ação não existia ou deixou de existir: é menos do que zero. O que não é número, ou é o mesmo escrito de outro jeito, só "muda". */
function numero(campo: string, de: string | null, para: string | null): Mudanca[] {
  if (de === para) return [];
  const [antes, depois] = [Number(de ?? -1), Number(para ?? -1)];
  if (depois > antes) return [{ campo, de, para, sentido: LIBERA }];
  return [{ campo, de, para, sentido: depois < antes ? RESTRINGE : MUDA }];
}

const nomes = (campo: string, antes: string[], depois: string[]): Mudanca[] => [
  ...depois.filter((n) => !antes.includes(n)).map((n) => ({ campo, de: null, para: n, sentido: LIBERA })),
  ...antes.filter((n) => !depois.includes(n)).map((n) => ({ campo, de: n, para: null, sentido: RESTRINGE })),
];

function daAcao(campo: string, antes?: ComIas, depois?: ComIas): Mudanca[] {
  const existe: Mudanca[] = Boolean(antes) === Boolean(depois) ? [] : [
    { campo, de: antes ? "permitido" : null, para: depois ? "permitido" : null, sentido: depois ? LIBERA : RESTRINGE },
  ];
  return [...existe, ...nomes(`${campo}.ias`, antes?.ias ?? [], depois?.ias ?? [])];
}

function doReembolso(campo: string, antes?: Reembolso, depois?: Reembolso): Mudanca[] {
  const valor = (qual: "valor_direto" | "valor_com_aprovacao") => numero(`${campo}.${qual}`, antes?.[qual] ?? null, depois?.[qual] ?? null);
  const [de, para] = [antes?.aprovadores ?? null, depois?.aprovadores ?? null];
  const aprovadores = de === para ? [] : [{ campo: `${campo}.aprovadores`, de, para, sentido: MUDA }];
  return [...daAcao(campo, antes, depois), ...valor("valor_direto"), ...valor("valor_com_aprovacao"), ...aprovadores];
}

function daEquipe(nome: string, antes?: Equipe, depois?: Equipe): Mudanca[] {
  const campo = `equipes.${nome}`;
  const existe = Boolean(antes) === Boolean(depois) ? [] : [{ campo, de: antes ? "existia" : null, para: depois ? "criada" : null, sentido: MUDA }];
  return [
    ...existe,
    ...daAcao(`${campo}.consultar_pedido`, antes?.consultar_pedido, depois?.consultar_pedido),
    ...doReembolso(`${campo}.reembolsar_pedido`, antes?.reembolsar_pedido, depois?.reembolsar_pedido),
    ...daAcao(`${campo}.ver_solicitacao`, antes?.ver_solicitacao, depois?.ver_solicitacao),
  ];
}

const propria = <T>(tabela: Record<string, T>, nome: string) => (Object.hasOwn(tabela, nome) ? tabela[nome] : undefined);

/**
 * O que a pessoa confere antes de enviar. Quem aprova vê a lista calculada pela central, e não esta. As duas têm de dizer o mesmo:
 * `central.contrato.test.ts` compara.
 */
export function mudancasEntre(antes: ConteudoDasRegras, depois: ConteudoDasRegras): Mudanca[] {
  const doLimite = (campo: string) => {
    const { le } = LIMITES.find((l) => l.campo === campo)!;
    return numero(campo, le(antes), le(depois));
  };
  return [
    ...["prazo_da_solicitacao_minutos", "chamadas_por_minuto", "reembolso_direto_por_dia", "gastos.tokens_por_pessoa_por_dia"].flatMap(doLimite),
    ...Object.keys(depois.telas).sort().flatMap((tela) => nomes(`telas.${tela}`, antes.telas[tela] ?? [], depois.telas[tela])),
    ...emOrdem([...Object.keys(antes.equipes), ...Object.keys(depois.equipes)]).flatMap((e) => daEquipe(e, propria(antes.equipes, e), propria(depois.equipes, e))),
  ];
}
