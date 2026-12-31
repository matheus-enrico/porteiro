"use client";

import { codigoDaIa, nomeDaEquipe, nomeDaIa } from "@/lib/historico";
import { ACOES, type Acao, type ComIas, type Equipe, type Reembolso } from "@/lib/regras";
import { CampoDeNumero, EscolhaDeEquipe, ListaDeNomes } from "./CampoDasRegras";

type Props = {
  nome: string;
  equipe: Equipe;
  /** Como a equipe era. Desligar uma ação e ligar de novo traz de volta o que havia. */
  antes?: Equipe;
  equipes: string[];
  ias: string[];
  /** Citada no que só muda pelo arquivo: apagá-la seria recusado. */
  trancada: boolean;
  aoMudar: (equipe: Equipe) => void;
  aoApagar: () => void;
};

const NOVAS: Record<Acao, ComIas | Reembolso> = {
  consultar_pedido: { ias: [] },
  reembolsar_pedido: { ias: [], valor_direto: "", valor_com_aprovacao: "", aprovadores: "" },
  ver_solicitacao: { ias: [] },
};

function Valores({ campo, reembolso, equipes, aoMudar }: { campo: string; reembolso: Reembolso; equipes: string[]; aoMudar: (reembolso: Reembolso) => void }) {
  return (
    <div className="valores">
      <CampoDeNumero
        campo={`${campo}.valor_direto`} rotulo="Reembolso direto por pedido" emEuros valor={reembolso.valor_direto}
        aoMudar={(v) => aoMudar({ ...reembolso, valor_direto: v })}
      />
      <CampoDeNumero
        campo={`${campo}.valor_com_aprovacao`} rotulo="Com aprovação, por pedido" emEuros valor={reembolso.valor_com_aprovacao}
        aoMudar={(v) => aoMudar({ ...reembolso, valor_com_aprovacao: v })}
      />
      <EscolhaDeEquipe
        campo={`${campo}.aprovadores`} rotulo="Quem aprova" valor={reembolso.aprovadores} opcoes={equipes} escreve={nomeDaEquipe}
        aoMudar={(aprovadores) => aoMudar({ ...reembolso, aprovadores })}
      />
    </div>
  );
}

export function EquipeNoRascunho({ nome, equipe, antes, equipes, ias, trancada, aoMudar, aoApagar }: Props) {
  const muda = (acao: Acao, nova?: ComIas) => aoMudar({ ...equipe, [acao]: nova });
  return (
    <div className="equipe" role="group" aria-label={`Equipe ${nomeDaEquipe(nome)}`}>
      <div className="nome-da-equipe">
        <h3>{nomeDaEquipe(nome)}</h3>
        {trancada ? <p className="fraco">Só se apaga pelo arquivo</p> : (
          <button type="button" className="bt bt-nao" aria-label={`Apagar a equipe ${nomeDaEquipe(nome)}`} onClick={aoApagar}>Apagar</button>
        )}
      </div>
      {ACOES.map(({ acao, faz, verbo }) => {
        const dela = equipe[acao];
        const campo = `equipes.${nome}.${acao}`;
        return (
          <div className="acao" key={acao}>
            <label className="liga">
              <input type="checkbox" checked={Boolean(dela)} onChange={(e) => muda(acao, e.target.checked ? (antes?.[acao] ?? NOVAS[acao]) : undefined)} />
              {faz}
            </label>
            {acao === "reembolsar_pedido" && equipe.reembolsar_pedido && (
              <Valores campo={campo} reembolso={equipe.reembolsar_pedido} equipes={equipes} aoMudar={(r) => muda(acao, r)} />
            )}
            {dela && (
              <ListaDeNomes
                campo={`${campo}.ias`} rotulo={verbo} adicionar={`Adicionar IA para ${verbo}`} vazio="Adicionar IA" nomes={dela.ias} conhecidos={ias}
                escreve={nomeDaIa} novo={codigoDaIa} aoMudar={(novas) => muda(acao, { ...dela, ias: novas })}
              />
            )}
          </div>
        );
      })}
    </div>
  );
}
