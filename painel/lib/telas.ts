/** As telas do painel, na ordem do cabeçalho. A primeira que a pessoa tem é onde ela entra. */
export const TELAS = [
  { tela: "aprovacoes", nome: "Aprovações", endereco: "/aprovacoes" },
  { tela: "historico", nome: "Histórico", endereco: "/historico" },
  { tela: "bloqueios", nome: "Bloqueios", endereco: "/bloqueios" },
  { tela: "assistente", nome: "Assistente", endereco: "/assistente" },
  { tela: "gastos", nome: "Gastos", endereco: "/gastos" },
  { tela: "regras", nome: "Regras", endereco: "/regras" },
] as const;

export const INICIO = "/";

export type Tela = (typeof TELAS)[number]["tela"];
export const telasDe = (quais: string[]) => TELAS.filter((t) => quais.includes(t.tela));
