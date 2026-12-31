"use client";

import { useState } from "react";
import { nomeDaEquipe } from "@/lib/historico";
import { quando, type RegrasDaTela } from "@/lib/regras";
import { MotivoEscrito, Mudancas } from "./Mudancas";
import { MotivoDeNegar } from "./Solicitacao";

export type AcaoNaProposta = "aprovar" | "negar" | "retirar";
type Props = { dados: RegrasDaTela; ocupada: boolean; aoResolver: (id: string, acao: AcaoNaProposta, motivo?: string) => Promise<void> };

function Botoes({ id, pode, ocupada, aoResolver }: Omit<Props, "dados"> & { id: string; pode: RegrasDaTela["pode"] }) {
  const [negando, setNegando] = useState(false);
  const [enviada, setEnviada] = useState<AcaoNaProposta>();
  // Até a tela mostrar como ficou: a proposta resolvida ainda está aqui, e um segundo clique não serve para nada.
  const parada = enviada !== undefined || ocupada;

  async function envia(acao: AcaoNaProposta, motivo?: string) {
    setEnviada(acao);
    await aoResolver(id, acao, motivo);
    setEnviada(undefined);
  }

  if (negando) return <MotivoDeNegar oque="proposta" enviando={parada} aoVoltar={() => setNegando(false)} aoNegar={(motivo) => envia("negar", motivo)} />;
  if (pode.aprovar) {
    return (
      <div className="acoes">
        <button type="button" className="bt bt-nao" disabled={parada} onClick={() => setNegando(true)}>Negar</button>
        <button type="button" className="bt bt-sim" disabled={parada} onClick={() => envia("aprovar")}>{enviada ? "Aprovando" : "Aprovar"}</button>
      </div>
    );
  }
  return (
    <div className="espera-outra">
      <p>Espera a aprovação de outra pessoa.</p>
      {pode.retirar && <button type="button" className="bt bt-nao" disabled={parada} onClick={() => envia("retirar")}>{enviada ? "Retirando" : "Retirar"}</button>}
    </div>
  );
}

/** A proposta que espera. O que muda foi calculado pela central, e os botões são os que ela diz que a pessoa pode usar. */
export function PropostaAberta({ dados: { proposta, pode, fuso }, ...resto }: Props) {
  if (!proposta) return null;
  const { id, nome, equipe, motivo, mudancas, criadaEm } = proposta;
  return (
    <section className="proposta escuro" aria-labelledby="aberta">
      <div>
        <h2 id="aberta">Proposta de {nome}</h2>
        <p className="fraco">{nomeDaEquipe(equipe)}, {quando(criadaEm, fuso)}. Até alguém aprovar, valem as regras de antes.</p>
      </div>
      <Mudancas mudancas={mudancas} />
      <MotivoEscrito por={nome}>{motivo}</MotivoEscrito>
      <Botoes id={id} pode={pode} {...resto} />
    </section>
  );
}
