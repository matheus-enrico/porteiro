import type { CSSProperties } from "react";
import { milhares } from "@/lib/assistente";
import { diaEscrito, doTeto, type Gasto } from "@/lib/gastos";
import { nomeDaEquipe } from "@/lib/historico";

function Linha({ gasto: g, teto }: { gasto: Gasto; teto: number }) {
  const { escrito, parte, perto } = doTeto(g.tokens, teto);
  return (
    <tr>
      <td className="dia">{diaEscrito(g.dia)}</td>
      <td className="nome">{g.nome} {g.equipe && <span className="fraco">{nomeDaEquipe(g.equipe)}</span>}</td>
      <td className="vezes">{milhares(g.chamadas)} <span className="unidade">{g.chamadas === 1 ? "chamada" : "chamadas"}</span></td>
      <td className="tokens">{milhares(g.tokens)} <span className="unidade">tokens</span>{g.estimado && <> <span className="fraco">Estimado</span></>}</td>
      <td className="teto">
        <div className={perto ? "uso perto" : "uso"}><i style={{ "--usado": `${parte}%` } as CSSProperties} /><span>{escrito}</span></div>
      </td>
    </tr>
  );
}

export const TabelaDosGastos = ({ linhas, teto }: { linhas: Gasto[]; teto: number }) => (
  <table className="gastos">
    <thead>
      <tr><th>Dia</th><th>Pessoa</th><th className="vezes">Chamadas ao modelo</th><th className="tokens">Tokens</th><th className="teto">Quanto do teto</th></tr>
    </thead>
    <tbody>{linhas.map((g) => <Linha key={`${g.dia} ${g.pessoa}`} gasto={g} teto={teto} />)}</tbody>
  </table>
);
