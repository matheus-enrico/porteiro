"use client";

import { useRouter } from "next/navigation";
import { useTransition } from "react";
import { enderecoDosGastos, PERIODOS_DOS_GASTOS, type FiltrosDosGastos as DosGastos } from "@/lib/gastos";
import { Escolha, EscolhaDePessoa, Filtros } from "./Filtros";

export function FiltrosDosGastos({ filtros, nomeDaPessoa }: { filtros: DosGastos; nomeDaPessoa: string }) {
  const router = useRouter();
  const [carregando, comeca] = useTransition();
  const muda = (novo: Partial<DosGastos>) => comeca(() => router.push(enderecoDosGastos(filtros, novo)));
  return (
    <Filtros carregando={carregando}>
      <Escolha rotulo="Período" valor={String(filtros.dias)} opcoes={PERIODOS_DOS_GASTOS} aoMudar={(v) => muda({ dias: Number(v) })} />
      <EscolhaDePessoa pessoa={filtros.pessoa} nome={nomeDaPessoa} rota="/gastos/pessoas" aoMudar={(pessoa) => muda({ pessoa })} />
    </Filtros>
  );
}
