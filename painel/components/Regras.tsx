"use client";

import { useRouter } from "next/navigation";
import { useState, useTransition, type ReactNode } from "react";
import { pergunta } from "@/lib/navegador";
import { quando, type RegrasDaTela } from "@/lib/regras";
import { Ditos, type Dito } from "./Ditos";
import { ProporRegras } from "./ProporRegras";
import { PropostaAberta, type AcaoNaProposta } from "./PropostaAberta";
import { RegrasValendo } from "./RegrasValendo";

function desdeQuando({ versao: { origem, desde, propostaPor, aprovadaPor }, fuso }: RegrasDaTela) {
  const quem = origem === "arquivo" ? "Vieram do arquivo." : `Propostas por ${propostaPor} e aprovadas por ${aprovadaPor}.`;
  return `Valem desde ${quando(desde, fuso)}. ${quem}`;
}

/** `children` são as mudanças anteriores. Somem enquanto a pessoa propõe: mudar de página ali apagaria o que ela escreveu. */
export function Regras({ dados, children }: { dados: RegrasDaTela; children: ReactNode }) {
  const router = useRouter();
  const [propondo, setPropondo] = useState(false);
  const [dito, setDito] = useState<Dito>();
  const [atualizando, comeca] = useTransition();
  const atualiza = () => comeca(() => router.refresh());

  async function manda(endereco: string, corpo?: object) {
    setDito(undefined);
    const volta = await pergunta(endereco, { method: "POST", body: corpo && JSON.stringify(corpo) });
    if (volta.saida) router.replace(volta.saida);
    return volta;
  }

  async function resolve(id: string, acao: AcaoNaProposta, motivo?: string) {
    const { certo, saida, frase } = await manda(`/regras/propostas/${id}/${acao}`, motivo ? { motivo } : undefined);
    if (saida) return;
    setDito({ certo, frase });
    // Também na recusa: ela pode ser porque a proposta já foi resolvida.
    atualiza();
  }

  async function propoe(corpo: object) {
    const volta = await manda("/regras/propostas", corpo);
    if (volta.certo) {
      setPropondo(false);
      setDito({ certo: true, frase: volta.frase });
      atualiza();
    }
    return volta;
  }

  function desiste() {
    setPropondo(false);
    atualiza();
  }

  return (
    <>
      <Ditos dito={dito} />
      <main className="regras" aria-busy={atualizando}>
        <div className="abre">
          <div>
            <h1>Regras</h1>
            <p className="fraco">{desdeQuando(dados)}</p>
          </div>
          {dados.pode.propor && !propondo && (
            <button
              type="button" className="bt bt-nao" disabled={atualizando}
              onClick={() => {
                setDito(undefined);
                setPropondo(true);
              }}
            >
              Propor mudança
            </button>
          )}
        </div>
        {propondo ? <ProporRegras dados={dados} propoe={propoe} aoDesistir={desiste} /> : (
          <>
            <PropostaAberta key={dados.proposta?.id} dados={dados} ocupada={atualizando} aoResolver={resolve} />
            <RegrasValendo regras={dados.regras} />
            {children}
          </>
        )}
      </main>
    </>
  );
}
