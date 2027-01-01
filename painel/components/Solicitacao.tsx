"use client";

import { useState, type CSSProperties } from "react";
import { tempoQueResta, type Acao, type Solicitacao } from "@/lib/aprovacoes";
import { dinheiro, nomeDaIa } from "@/lib/historico";

export type Resolve = (id: string, acao: Acao, motivo?: string) => Promise<void>;
type Props = { solicitacao: Solicitacao; agora: number; primeira: boolean; minha: boolean; aoResolver: Resolve };

/** A linha encolhe até a solicitação vencer. O tempo está sempre escrito junto. */
export const Relogio = ({ parte }: { parte: number }) => <i className="relogio" style={{ "--resta": `${parte}%` } as CSSProperties} />;

/** O motivo de quem nega, no lugar dos dois botões. `oque` é o que se nega. */
export function MotivoDeNegar({ oque, enviando, aoNegar, aoVoltar }: { oque: string; enviando: boolean; aoNegar: (motivo: string) => void; aoVoltar: () => void }) {
  const [motivo, setMotivo] = useState("");
  return (
    <form
      className="negar"
      onSubmit={(e) => {
        e.preventDefault();
        aoNegar(motivo);
      }}
    >
      <label className="campo">
        Motivo (opcional)
        <input className="entrada" type="text" maxLength={300} autoComplete="off" autoFocus value={motivo} onChange={(e) => setMotivo(e.target.value)} />
      </label>
      <div className="acoes">
        <button type="button" className="bt bt-nao" disabled={enviando} onClick={aoVoltar}>Voltar</button>
        <button type="submit" className="bt bt-nao" disabled={enviando}>{enviando ? "Negando" : `Negar ${oque}`}</button>
      </div>
    </form>
  );
}

function Acoes({ solicitacao: { id, valor }, primeira, aoResolver }: Props) {
  const [negando, setNegando] = useState(false);
  const [enviando, setEnviando] = useState<Acao>();
  const escrito = dinheiro(valor);

  async function envia(acao: Acao, motivo?: string) {
    setEnviando(acao);
    await aoResolver(id, acao, motivo);
    setEnviando(undefined);
  }

  if (negando) {
    return <MotivoDeNegar oque={escrito} enviando={enviando !== undefined} aoVoltar={() => setNegando(false)} aoNegar={(motivo) => envia("negar", motivo)} />;
  }
  const aprovar = (
    <button key="aprovar" type="button" className="bt bt-sim" aria-label={enviando ? undefined : `Aprovar ${escrito}`} disabled={enviando !== undefined} onClick={() => envia("aprovar")}>
      {enviando ? "Aprovando" : `Aprovar${primeira ? ` ${escrito}` : ""}`}
    </button>
  );
  const negar = (
    <button key="negar" type="button" className="bt bt-nao" aria-label={`Negar ${escrito}`} disabled={enviando !== undefined} onClick={() => setNegando(true)}>
      Negar
    </button>
  );
  return <div className="acoes">{primeira ? [aprovar, negar] : [negar, aprovar]}</div>;
}

const SemAcoes = ({ venceu }: { venceu: boolean }) => (
  <p className="fraco">{venceu ? "O prazo passou. Nada foi pago." : "Esta solicitação é sua: outra pessoa precisa resolver."}</p>
);

export function FaixaDaSolicitacao(props: Props) {
  const { solicitacao: s, agora, primeira, minha } = props;
  const tempo = tempoQueResta(s, agora);
  const conferido = (
    <div className="conferido">
      <p>Pedido {s.pedido}, de {dinheiro(s.valorDoPedido)}</p>
      <p>{s.nome}, pelo {nomeDaIa(s.ia)}</p>
      <p>{s.porque}</p>
    </div>
  );
  const fala = <div className="fala"><span>Texto enviado pela IA, não conferido</span><p>{s.textoDaIa}</p></div>;
  return (
    <li className={primeira ? "faixa primeira escuro" : "faixa"} id={`s-${s.id}`}>
      <Relogio parte={tempo?.parte ?? 0} />
      <div>
        <p className="resta">{tempo?.frase ?? "Venceu"}</p>
        <p className="valor">{dinheiro(s.valor).slice(0, -2)} <small>€</small></p>
      </div>
      {primeira ? <div className="meio">{conferido}{fala}</div> : <>{conferido}{fala}</>}
      {tempo && !minha ? <Acoes {...props} /> : <SemAcoes venceu={!tempo} />}
    </li>
  );
}
