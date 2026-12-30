"use client";

import { useState, type FormEvent } from "react";
import { nomeDoAlvo, TIPOS, type AlvoSugerido, type Tipo } from "@/lib/bloqueios";
import { nomeDaEquipe } from "@/lib/historico";
import type { Envia } from "./Bloqueios";
import { CampoDeNomes } from "./CampoDeNomes";

const NINGUEM = { chave: "", nome: "" };

const procura = (tipo: Tipo) => async (comeca: string) => {
  const resposta = await fetch(`/bloqueios/alvos?${new URLSearchParams({ tipo, comeca })}`);
  if (!resposta.ok) throw new Error(`a procura respondeu ${resposta.status}`);
  const alvos: AlvoSugerido[] = await resposta.json();
  return alvos.map((a) => ({ chave: a.alvo, nome: nomeDoAlvo(tipo, a.nome), detalhe: a.equipe ? nomeDaEquipe(a.equipe) : "" }));
};

const Tipos = ({ tipo, aoMudar }: { tipo: Tipo; aoMudar: (tipo: Tipo) => void }) => (
  <fieldset className="tipos">
    <legend>O que bloquear</legend>
    <div>
      {TIPOS.map((t) => (
        <label key={t.tipo}><input type="radio" name="tipo" checked={t.tipo === tipo} onChange={() => aoMudar(t.tipo)} />{t.nome}</label>
      ))}
    </div>
  </fieldset>
);

/** A frase do que falta fica no lugar da ajuda. */
const Ajuda = ({ id, falta, children }: { id: string; falta?: string | false; children?: string }) =>
  falta || children ? <small id={id} className={falta ? "falta" : undefined}>{falta || children}</small> : null;

export function FormularioDeBloqueio({ envia }: { envia: Envia }) {
  const [tipo, setTipo] = useState<Tipo>("pessoa");
  const [alvo, setAlvo] = useState(NINGUEM);
  const [motivo, setMotivo] = useState("");
  const [tentou, setTentou] = useState(false);
  const [enviando, setEnviando] = useState(false);
  /** Muda quando o campo do nome tem de começar de novo, vazio. */
  const [vez, setVez] = useState(0);
  const escolhido = TIPOS.find((t) => t.tipo === tipo)!;
  const faltaAlvo = tentou && !alvo.chave && "Escreva o nome e escolha na lista";
  const faltaMotivo = tentou && !motivo.trim() && "Escreva o motivo";

  function recomeca(novo: Tipo) {
    setTipo(novo);
    setAlvo(NINGUEM);
    setTentou(false);
    setVez(vez + 1);
  }

  async function bloqueia(evento: FormEvent) {
    evento.preventDefault();
    setTentou(true);
    if (!alvo.chave) return document.getElementById("alvo")?.focus();
    if (!motivo.trim()) return document.getElementById("motivo")?.focus();
    setEnviando(true);
    const certo = await envia("/bloqueios/bloquear", { tipo, alvo: alvo.chave, motivo });
    setEnviando(false);
    if (!certo) return;
    setMotivo("");
    recomeca(tipo);
  }

  return (
    <form className="bloquear escuro" onSubmit={bloqueia} noValidate>
      <h1>Bloquear agora</h1>
      <p>Vale na chamada seguinte e cancela as solicitações abertas. Uma pessoa bloqueada também perde o acesso ao painel.</p>
      <Tipos tipo={tipo} aoMudar={recomeca} />
      <div className="campo">
        <label htmlFor="alvo">{escolhido.nome}</label>
        <CampoDeNomes
          key={vez} id="alvo" rotulo={escolhido.nome} vazio={escolhido.vazio} nada={escolhido.nada} valor={alvo.nome} procura={procura(tipo)}
          aoEscolher={(chave, nome) => setAlvo({ chave, nome })} aoEscrever={() => setAlvo(NINGUEM)} descricao="ajuda-alvo" invalido={Boolean(faltaAlvo)}
        />
        <Ajuda id="ajuda-alvo" falta={faltaAlvo}>{escolhido.ajuda}</Ajuda>
      </div>
      <div className="campo cresce">
        <label htmlFor="motivo">Motivo (obrigatório)</label>
        <textarea
          className="entrada" id="motivo" maxLength={300} placeholder="Por que bloquear agora" value={motivo} onChange={(e) => setMotivo(e.target.value)}
          aria-invalid={Boolean(faltaMotivo)} aria-describedby={faltaMotivo ? "ajuda-motivo" : undefined}
        />
        <Ajuda id="ajuda-motivo" falta={faltaMotivo} />
      </div>
      <div className="finaliza">
        <button type="submit" className="bt bt-bloquear" disabled={enviando}>{enviando ? "Bloqueando" : "Bloquear"}</button>
        <p>Reembolsos já concluídos não são desfeitos.</p>
      </div>
    </form>
  );
}
