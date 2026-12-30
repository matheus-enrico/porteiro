import Link from "next/link";
import { Fragment } from "react";
import { decisao, dinheiro, endereco, hora, nomeDaEquipe, nomeDaIa, porque, type Filtros, type LinhaDoHistorico } from "@/lib/historico";
import { Caminho } from "./Chamada";

/** Quantas linhas o celular mostra antes de a pessoa pedir as outras. */
export const DE_INICIO = 14;

type Props = { linhas: LinhaDoHistorico[]; filtros: Filtros; fuso: string; escolhida?: number; etapas?: LinhaDoHistorico[] };
type DaLinha = { linha: LinhaDoHistorico; filtros: Filtros; fuso: string; classe: string };

const Falta = ({ children }: { children: string }) => <span className="fraco">{children}</span>;

function Linha({ linha: l, filtros, fuso, classe }: DaLinha) {
  const { dia, minuto } = hora(l.quando, fuso);
  const { nome, cor } = decisao(l.evento);
  return (
    <tr className={classe}>
      <td className="q">
        <Link
          href={endereco(filtros, { linha: l.id }, true)} scroll={false} prefetch={false} aria-current={classe === "atual" ? "true" : undefined}
          aria-label={`Ver a chamada das ${minuto}, ${nome.toLowerCase()}`}
        >
          {dia} <b>{minuto}</b>
        </Link>
      </td>
      <td className="p">{l.nome ?? "Sem crachá válido"} {l.equipe && <Falta>{nomeDaEquipe(l.equipe)}</Falta>}</td>
      <td className="i">{l.ia ? nomeDaIa(l.ia) : <Falta>Sem IA</Falta>}</td>
      <td className="f">{l.ferramenta ?? <Falta>Nenhuma</Falta>}</td>
      <td className="n">{l.parametros.pedido ?? <Falta>Nenhum</Falta>}</td>
      <td className="v">{l.parametros.valor && dinheiro(l.parametros.valor)}</td>
      <td className={`d ${cor}`}>{nome}</td>
      <td className="m">{porque(l)}</td>
    </tr>
  );
}

export function TabelaDoHistorico({ linhas, filtros, fuso, escolhida, etapas }: Props) {
  const classe = (id: number, i: number) => {
    if (id === escolhida) return "atual";
    return i < DE_INICIO ? "" : "resto";
  };
  return (
    <table>
      <thead>
        <tr>
          <th>Data e hora</th><th>Pessoa</th><th>IA</th><th>Ferramenta</th><th>Pedido</th><th className="v">Valor</th><th>Decisão</th><th>Motivo</th>
        </tr>
      </thead>
      <tbody>
        {linhas.map((l, i) => (
          <Fragment key={l.id}>
            <Linha linha={l} filtros={filtros} fuso={fuso} classe={classe(l.id, i)} />
            {l.id === escolhida && etapas && <tr className="dentro"><td colSpan={8}><Caminho etapas={etapas} fuso={fuso} /></td></tr>}
          </Fragment>
        ))}
      </tbody>
    </table>
  );
}
