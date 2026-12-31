"use client";

import { useRouter } from "next/navigation";
import { useTransition } from "react";
import { DECISOES, endereco, nomeDaIa, PERIODOS, type Filtros as DoHistorico } from "@/lib/historico";
import { Escolha, EscolhaDePessoa, Filtros } from "./Filtros";

type Props = { filtros: DoHistorico; nomeDaPessoa: string; ias: string[]; ferramentas: string[] };

export function FiltrosDoHistorico({ filtros, nomeDaPessoa, ias, ferramentas }: Props) {
  const router = useRouter();
  const [carregando, comeca] = useTransition();
  const muda = (novo: Partial<DoHistorico>) => comeca(() => router.push(endereco(filtros, novo)));
  return (
    <Filtros carregando={carregando}>
      <Escolha rotulo="Período" valor={String(filtros.dias)} opcoes={PERIODOS} aoMudar={(v) => muda({ dias: Number(v) })} />
      <EscolhaDePessoa pessoa={filtros.pessoa} nome={nomeDaPessoa} rota="/historico/pessoas" aoMudar={(pessoa) => muda({ pessoa })} />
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
    </Filtros>
  );
}
