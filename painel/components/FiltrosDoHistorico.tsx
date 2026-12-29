"use client";

import { useRouter } from "next/navigation";
import { useTransition } from "react";
import { DECISOES, endereco, nomeDaEquipe, nomeDaIa, PERIODOS, type Filtros, type PessoaSugerida } from "@/lib/historico";
import { CampoDeNomes } from "./CampoDeNomes";

type Opcao = { valor: string; nome: string };
type Props = { filtros: Filtros; nomeDaPessoa: string; ias: string[]; ferramentas: string[] };

async function procura(comeca: string) {
  const resposta = await fetch(`/historico/pessoas?${new URLSearchParams({ comeca })}`);
  if (!resposta.ok) throw new Error(`a procura respondeu ${resposta.status}`);
  const pessoas: PessoaSugerida[] = await resposta.json();
  return pessoas.map((p) => ({ chave: p.pessoa, nome: p.nome, detalhe: p.equipe ? nomeDaEquipe(p.equipe) : "" }));
}

function Escolha({ rotulo, valor, opcoes, aoMudar }: { rotulo: string; valor: string; opcoes: Opcao[]; aoMudar: (valor: string) => void }) {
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

export function FiltrosDoHistorico({ filtros, nomeDaPessoa, ias, ferramentas }: Props) {
  const router = useRouter();
  const [carregando, comeca] = useTransition();
  const muda = (novo: Partial<Filtros>) => comeca(() => router.push(endereco(filtros, novo)));
  return (
    <div className="filtros" role="group" aria-label="Filtros" aria-busy={carregando}>
      <span className="so-leitor" role="status">{carregando ? "Carregando" : ""}</span>
      <Escolha rotulo="Período" valor={String(filtros.dias)} opcoes={PERIODOS} aoMudar={(v) => muda({ dias: Number(v) })} />
      <div className="escolha">
        <CampoDeNomes
          key={filtros.pessoa} rotulo="Pessoa" vazio="Todas as pessoas" valor={nomeDaPessoa} procura={procura}
          aoEscolher={(pessoa) => muda({ pessoa })}
        />
      </div>
      <Escolha
        rotulo="IA" valor={filtros.ia} aoMudar={(ia) => muda({ ia })}
        opcoes={[{ valor: "", nome: "Todas as IAs" }, ...ias.map((ia) => ({ valor: ia, nome: nomeDaIa(ia) }))]}
      />
      <Escolha
        rotulo="Decisão" valor={filtros.evento} aoMudar={(evento) => muda({ evento })}
        opcoes={[{ valor: "", nome: "Todas as decisões" }, ...DECISOES]}
      />
      <Escolha
        rotulo="Ferramenta" valor={filtros.ferramenta} aoMudar={(ferramenta) => muda({ ferramenta })}
        opcoes={[{ valor: "", nome: "Todas as ferramentas" }, ...ferramentas.map((f) => ({ valor: f, nome: f }))]}
      />
    </div>
  );
}
