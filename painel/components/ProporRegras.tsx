"use client";

import { useEffect, useRef, useState, type FormEvent } from "react";
import { codigoDaEquipe, nomeDaEquipe, type Mudanca } from "@/lib/historico";
import type { Volta } from "@/lib/navegador";
import { aplica, mudancasEntre, rascunhoDe, semEquipe, type Rascunho } from "@/lib/rascunho";
import { ACOES, LIMITES, nomeDoCampo, problemaEscrito, TELAS_QUE_MUDAM, type ConteudoDasRegras, type ErroDaProposta, type RegrasDaTela } from "@/lib/regras";
import { CampoDeNumero, Falta, ListaDeNomes, Recusado } from "./CampoDasRegras";
import { EquipeNoRascunho } from "./EquipeNoRascunho";
import { Mudancas, quantasMudancas } from "./Mudancas";
import { Aviso } from "./Recado";
import { Fuso, Grupo, Trancadas } from "./RegrasValendo";

const MOTIVO_MAXIMO = 300;
const IAS_DE_SEMPRE = ["assistente", "claude-code", "codex"];

type Muda = (faz: (rascunho: Rascunho) => Rascunho) => void;

const iasDe = (regras: ConteudoDasRegras) =>
  [...new Set([...IAS_DE_SEMPRE, ...Object.values(regras.equipes).flatMap((e) => ACOES.flatMap(({ acao }) => e[acao]?.ias ?? []))])].sort();

function NovaEquipe({ existe, aoCriar }: { existe: (nome: string) => boolean; aoCriar: (nome: string) => void }) {
  const [escrito, setEscrito] = useState("");
  const [falta, setFalta] = useState<string>();

  function cria(evento: FormEvent) {
    evento.preventDefault();
    const nome = codigoDaEquipe(escrito.trim());
    if (!nome) return setFalta("Escreva o nome da equipe");
    if (existe(nome)) return setFalta("Esta equipe já existe");
    aoCriar(nome);
    setEscrito("");
  }

  return (
    <form className="nova-equipe" onSubmit={cria} noValidate>
      <div className="campo">
        <label htmlFor="nova-equipe">Nova equipe</label>
        <input
          className="entrada" id="nova-equipe" type="text" autoComplete="off" maxLength={50} placeholder="O mesmo nome do Keycloak" value={escrito}
          aria-invalid={Boolean(falta)} aria-describedby={falta && "falta-equipe"}
          onChange={(e) => {
            setEscrito(e.target.value);
            setFalta(undefined);
          }}
        />
        <Falta id="falta-equipe">{falta}</Falta>
      </div>
      <button type="submit" className="bt bt-nao">Adicionar equipe</button>
    </form>
  );
}

function Campos({ base, rascunho, muda }: { base: ConteudoDasRegras; rascunho: Rascunho; muda: Muda }) {
  const equipes = Object.keys(rascunho.equipes);
  const ias = iasDe(base);
  const doArquivo = [...base.telas.regras, ...base.aprovadores_das_regras];
  return (
    <>
      <Grupo nome="Limites">
        <div className="limites">
          {LIMITES.map(({ campo, nome, unidade, dinheiro: emEuros }) => (
            <CampoDeNumero
              key={campo} campo={campo} rotulo={unidade && !emEuros ? `${nome} (${unidade})` : nome} emEuros={emEuros} valor={rascunho.limites[campo]}
              aoMudar={(v) => muda((r) => ({ ...r, limites: { ...r.limites, [campo]: v } }))}
            />
          ))}
        </div>
        <Fuso fuso={base.fuso} />
      </Grupo>
      <Grupo nome="Equipes">
        {equipes.map((nome) => (
          <EquipeNoRascunho
            key={nome} nome={nome} equipe={rascunho.equipes[nome]} antes={rascunhoDaBase(base, nome)} equipes={equipes} ias={ias} trancada={doArquivo.includes(nome)}
            aoMudar={(equipe) => muda((r) => ({ ...r, equipes: { ...r.equipes, [nome]: equipe } }))} aoApagar={() => muda((r) => semEquipe(r, nome))}
          />
        ))}
        <NovaEquipe existe={(nome) => equipes.includes(nome)} aoCriar={(nome) => muda((r) => ({ ...r, equipes: { ...r.equipes, [nome]: {} } }))} />
      </Grupo>
      <Grupo nome="Telas">
        <div className="telas-que-mudam">
          {TELAS_QUE_MUDAM.map(({ tela, nome }) => (
            <div key={tela}>
              <h3>{nome}</h3>
              <ListaDeNomes
                campo={`telas.${tela}`} rotulo={`tela ${nome}`} adicionar={`Adicionar equipe à tela ${nome}`} vazio="Adicionar equipe" nomes={rascunho.telas[tela] ?? []}
                conhecidos={equipes} escreve={nomeDaEquipe} aoMudar={(quais) => muda((r) => ({ ...r, telas: { ...r.telas, [tela]: quais } }))}
              />
            </div>
          ))}
        </div>
        <dl className="quem-abre"><Trancadas regras={base} /></dl>
      </Grupo>
    </>
  );
}

const rascunhoDaBase = (base: ConteudoDasRegras, nome: string) => (Object.hasOwn(base.equipes, nome) ? rascunhoDe(base).equipes[nome] : undefined);

type DaRevisao = { mudancas: Mudanca[]; motivo: string; problema?: string; enviando: boolean; aoEscrever: (motivo: string) => void; aoVoltar: () => void; aoEnviar: () => void };

function Revisao({ mudancas, motivo, problema, enviando, aoEscrever, aoVoltar, aoEnviar }: DaRevisao) {
  const [tentou, setTentou] = useState(false);
  const titulo = useRef<HTMLHeadingElement>(null);
  const falta = tentou && !motivo.trim() ? "Escreva o motivo" : problema;

  useEffect(() => {
    titulo.current?.focus();
    titulo.current?.scrollIntoView?.({ block: "center" });
  }, []);

  function envia(evento: FormEvent) {
    evento.preventDefault();
    setTentou(true);
    if (motivo.trim()) aoEnviar();
    else document.getElementById("motivo")?.focus();
  }

  return (
    <section className="proposta escuro" aria-labelledby="revisao">
      <h2 id="revisao" ref={titulo} tabIndex={-1}>O que vai mudar</h2>
      <Mudancas mudancas={mudancas} />
      <form onSubmit={envia} noValidate>
        <div className="campo">
          <label htmlFor="motivo">Motivo (obrigatório)</label>
          <textarea
            className="entrada" id="motivo" maxLength={MOTIVO_MAXIMO} placeholder="Quem aprova lê isto" value={motivo} readOnly={enviando}
            onChange={(e) => aoEscrever(e.target.value)} aria-invalid={Boolean(falta)} aria-describedby={falta && "falta-motivo"}
          />
          <Falta id="falta-motivo">{falta}</Falta>
        </div>
        <p className="fraco">Outra pessoa precisa aprovar. Até lá, valem as regras de agora.</p>
        <div className="acoes">
          <button type="button" className="bt bt-nao" disabled={enviando} onClick={aoVoltar}>Voltar</button>
          <button type="submit" className="bt bt-sim" disabled={enviando}>{enviando ? "Enviando" : "Enviar proposta"}</button>
        </div>
      </form>
    </section>
  );
}

type Props = {
  dados: RegrasDaTela;
  /** Diz se a proposta foi feita. O que não deu certo volta para cá, onde o que a pessoa escreveu continua. */
  propoe: (corpo: { partida: string; regras: string; motivo: string }) => Promise<Volta>;
  aoDesistir: () => void;
};

export function ProporRegras({ dados, propoe, aoDesistir }: Props) {
  // As regras de quando ela começou, e não as da última leitura: se mudaram no meio, a central precisa saber e recusar.
  const [{ regras: base, versao }] = useState(dados);
  const [rascunho, setRascunho] = useState(() => rascunhoDe(dados.regras));
  const [motivo, setMotivo] = useState("");
  const [revendo, setRevendo] = useState(false);
  const [enviando, setEnviando] = useState(false);
  const [recusado, setRecusado] = useState<ErroDaProposta>();
  const [aviso, setAviso] = useState<string>();
  const tela = useRef<HTMLDivElement>(null);
  const novas = aplica(rascunho, base);
  const mudancas = mudancasEntre(base, novas);
  const doMotivo = recusado?.campo === "motivo" ? problemaEscrito(recusado.problema) : undefined;

  useEffect(() => {
    if (recusado) tela.current?.querySelector<HTMLElement>('[aria-invalid="true"]')?.focus();
  }, [recusado]);

  const muda: Muda = (faz) => {
    setRascunho(faz);
    setRecusado(undefined);
    setAviso(undefined);
  };

  async function envia() {
    setEnviando(true);
    setAviso(undefined);
    setRecusado(undefined);
    const { certo, frase, lido } = await propoe({ partida: String(versao.numero), regras: JSON.stringify(novas), motivo });
    if (certo) return;
    setEnviando(false);
    const { campo, problema } = (lido ?? {}) as Partial<ErroDaProposta>;
    if (!campo || !problema) return setAviso(frase);
    setAviso(`${nomeDoCampo(campo)}. ${problemaEscrito(problema)}.`);
    setRecusado({ campo, problema });
    setRevendo(campo === "motivo");
  }

  function troca(para: boolean) {
    setRevendo(para);
    setAviso(undefined);
    setRecusado(undefined);
  }

  return (
    <div className="propor" ref={tela}>
      <Recusado value={recusado}>
        {revendo ? (
          <Revisao mudancas={mudancas} motivo={motivo} problema={doMotivo} enviando={enviando} aoEscrever={setMotivo} aoVoltar={() => troca(false)} aoEnviar={envia} />
        ) : <Campos base={base} rascunho={rascunho} muda={muda} />}
      </Recusado>
      <div className="pe-da-proposta">
        {aviso && <Aviso>{aviso}</Aviso>}
        {!revendo && (
          <div>
            <p role="status">{quantasMudancas(mudancas.length)}</p>
            <button type="button" className="bt bt-nao" onClick={aoDesistir}>Desistir</button>
            <button type="button" className="bt bt-sim" disabled={mudancas.length === 0} onClick={() => troca(true)}>Ver e enviar</button>
          </div>
        )}
      </div>
    </div>
  );
}
