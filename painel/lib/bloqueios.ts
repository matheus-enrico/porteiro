import { hora, nomeDaEquipe, nomeDaIa } from "@/lib/historico";

export type Tipo = "pessoa" | "ia" | "ferramenta";
/** `equipe` só existe para pessoas. */
export type Bloqueio = { id: string; tipo: Tipo; alvo: string; nome: string; equipe: string | null; motivo: string; quemBloqueou: string; quando: string };
/** `quantos` são todos os que valem agora, e `agora` é o relógio da central. */
export type PaginaDeBloqueios = { bloqueios: Bloqueio[]; mais: boolean; quantos: number; agora: string; fuso: string };
export type AlvoSugerido = { alvo: string; nome: string; equipe: string | null };

/** Como cada tipo se escreve na tela, e a quem o bloqueio dele atinge. */
export const TIPOS: { tipo: Tipo; nome: string; vazio: string; ajuda: string; nada: string }[] = [
  { tipo: "pessoa", nome: "Pessoa", vazio: "Escreva o nome", ajuda: "Você não pode bloquear a si mesmo.", nada: "Ninguém com este nome" },
  { tipo: "ia", nome: "IA", vazio: "Escreva o nome da IA", ajuda: "Vale para todas as pessoas que usam esta IA.", nada: "Nada com este nome" },
  { tipo: "ferramenta", nome: "Ferramenta", vazio: "Escreva o nome da ferramenta", ajuda: "Vale para todas as pessoas e todas as IAs.", nada: "Nada com este nome" },
];

export const nomeDoAlvo = (tipo: Tipo, nome: string) => (tipo === "ia" ? nomeDaIa(nome) : nome);

export function oQueE({ tipo, equipe }: Bloqueio) {
  const nome = TIPOS.find((t) => t.tipo === tipo)?.nome ?? tipo;
  return equipe ? `${nome}, ${nomeDaEquipe(equipe)}` : nome;
}

export function desdeQuando(quando: string, agora: string, fuso: string) {
  const [la, ca] = [hora(quando, fuso), hora(agora, fuso)];
  if (la.ano !== ca.ano) return `${la.dia}/${la.ano} às ${la.minuto}`;
  return `${la.dia === ca.dia ? "hoje" : la.dia} às ${la.minuto}`;
}

export const enderecoDosBloqueios = (pagina: number) => (pagina > 1 ? `/bloqueios?pagina=${pagina}` : "/bloqueios");
