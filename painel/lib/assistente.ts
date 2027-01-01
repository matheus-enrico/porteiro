import { dinheiro, naTabela } from "@/lib/historico";

/** O que foi feito, pela resposta do Porteiro, e nunca pelo texto da IA. `pedido` e `valor` são o que se pediu a ele. */
export type Acao = {
  ferramenta: string;
  pedido: string | null;
  valor: string | null;
  resultado: string;
  mensagem: string;
  solicitacao: string | null;
  dados: { numero: number; situacao: string; data: string; valor: string } | null;
};
/** Por que a mensagem parou no meio. */
export type Parada = { tipo: string; texto: string; volta_em: string | null };
/** `resposta` é o texto da IA, não conferido. */
export type Mensagem = { id: string; texto: string; resposta: string | null; feito: Acao[]; aviso: Parada | null; respondendo: boolean };
/** `demonstracao` é nulo até a primeira resposta do modelo. */
export type Conversa = { mensagens: Mensagem[]; demonstracao: boolean | null };
export type GastoDeHoje = { tokens: number; teto: number; estimado: boolean; voltaEm: string };
/** O que a tela recebe ao se atualizar. `hoje` é nulo se a central não disse. */
export type Atualizada = Conversa & { hoje: GastoDeHoje | null };
/** Não se chama `mensagem`: nas respostas do painel, esse campo é a frase para a pessoa. */
export type Respondida = { respondida: Mensagem; demonstracao: boolean | null; hoje: GastoDeHoje | null };

const RESULTADOS: Record<string, { nome: string; cor: string }> = {
  "concluído": { nome: "Concluído", cor: "sim" },
  "concluída": { nome: "Concluído", cor: "sim" },
  aguardando: { nome: "Aguardando aprovação", cor: "espera" },
  aprovada: { nome: "Aprovado", cor: "espera" },
  negado: { nome: "Negado", cor: "nao" },
  negada: { nome: "Negado", cor: "nao" },
  vencida: { nome: "Vencido", cor: "" },
  cancelada: { nome: "Cancelado", cor: "nao" },
  falhou: { nome: "Falhou", cor: "nao" },
  sem_resposta: { nome: "Sem resposta", cor: "espera" },
};

const maiuscula = (frase: string) => frase.charAt(0).toUpperCase() + frase.slice(1);
const doPedido = (oque: string, pedido: string | null) => (pedido ? `${oque} do pedido ${pedido}` : oque);

function consulta({ pedido, dados, mensagem }: Acao) {
  const detalhe = dados ? `Pedido ${dados.situacao}, de ${dados.data.split("-").reverse().join("/")}. Nada foi pago.` : maiuscula(mensagem);
  return { titulo: doPedido("Consulta", pedido), valor: dados && dinheiro(dados.valor), detalhe };
}

/** Quem vê uma solicitação só recebe a situação. O pedido e o valor são os da ação que a criou, se ela ainda está na conversa. */
function reembolso(acao: Acao, todas: Acao[]) {
  const origem = acao.pedido ? acao : (todas.find((a) => a.pedido && a.solicitacao && a.solicitacao === acao.solicitacao) ?? acao);
  return { titulo: doPedido("Reembolso", origem.pedido), valor: origem.valor && dinheiro(origem.valor), detalhe: maiuscula(acao.mensagem) };
}

/** Uma ação, como a tela a conta. */
export function oQueFoiFeito(acao: Acao, todas: Acao[]) {
  const situacao = naTabela(RESULTADOS, acao.resultado) ?? { nome: maiuscula(acao.resultado), cor: "" };
  return { ...(acao.ferramenta === "consultar_pedido" ? consulta(acao) : reembolso(acao, todas)), situacao };
}

export const milhares = (quantos: number | string) => String(quantos).replace(/\B(?=(\d{3})+$)/g, ".");
export const usadoHoje = ({ tokens, teto, estimado }: GastoDeHoje) =>
  `Hoje: ${milhares(tokens)} de ${milhares(teto)} tokens${estimado ? " (estimado)" : ""}`;
