"use client";

import type { ReactNode } from "react";
import { nomeDaEquipe, type PessoaSugerida } from "@/lib/historico";
import { CampoDeNomes } from "./CampoDeNomes";

export type Opcao = { valor: string; nome: string };

export function Escolha({ rotulo, valor, opcoes, aoMudar }: { rotulo: string; valor: string; opcoes: Opcao[]; aoMudar: (valor: string) => void }) {
  return (
    <label className="escolha">
      <span className="so-leitor">{rotulo}</span>
      <select value={valor} onChange={(e) => aoMudar(e.target.value)}>
        {opcoes.map((o) => <option key={o.valor} value={o.valor}>{o.nome}</option>)}
      </select>
      <svg viewBox="0 0 16 16" aria-hidden="true"><path d="M4 6.5 8 10.5 12 6.5" /></svg>
    </label>
  );
}

const procuraEm = (rota: string) => async (comeca: string) => {
  const resposta = await fetch(`${rota}?${new URLSearchParams({ comeca })}`);
  if (!resposta.ok) throw new Error(`a procura respondeu ${resposta.status}`);
  const pessoas: PessoaSugerida[] = await resposta.json();
  return pessoas.map((p) => ({ chave: p.pessoa, nome: p.nome, detalhe: p.equipe ? nomeDaEquipe(p.equipe) : "" }));
};

/** `rota` é a da própria tela: cada uma sugere só quem a pessoa pode ver ali. */
export const EscolhaDePessoa = ({ pessoa, nome, rota, aoMudar }: { pessoa: string; nome: string; rota: string; aoMudar: (pessoa: string) => void }) => (
  <div className="escolha">
    <CampoDeNomes key={pessoa} rotulo="Pessoa" vazio="Todas as pessoas" valor={nome} procura={procuraEm(rota)} aoEscolher={aoMudar} />
  </div>
);

export const Filtros = ({ carregando, children }: { carregando: boolean; children: ReactNode }) => (
  <div className="filtros" role="group" aria-label="Filtros" aria-busy={carregando}>
    <span className="so-leitor" role="status">{carregando ? "Carregando" : ""}</span>
    {children}
  </div>
);
