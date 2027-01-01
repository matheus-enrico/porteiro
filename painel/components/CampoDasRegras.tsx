"use client";

import { createContext, useContext, useEffect, useId, useRef } from "react";
import { semEnfeite } from "@/lib/historico";
import { problemaEscrito, type ErroDaProposta } from "@/lib/regras";
import { CampoDeNomes, type Sugestao } from "./CampoDeNomes";

/** O campo que a central recusou. Cada campo da tela pergunta se é ele. */
export const Recusado = createContext<ErroDaProposta | undefined>(undefined);

function useProblema(campo: string) {
  const recusado = useContext(Recusado);
  return recusado?.campo === campo ? problemaEscrito(recusado.problema) : undefined;
}

export const Falta = ({ id, children }: { id: string; children?: string }) => (children ? <small className="falta" id={id}>{children}</small> : null);

type DeNumero = { campo: string; rotulo: string; valor: string; emEuros?: boolean; aoMudar: (valor: string) => void };

/** Dinheiro ou número, escrito como a pessoa quiser. Não é type="number": ele some com o que não entende, e aqui nada pode sumir. */
export function CampoDeNumero({ campo, rotulo, valor, emEuros, aoMudar }: DeNumero) {
  const id = useId();
  const problema = useProblema(campo);
  return (
    <div className="campo de-numero">
      <label htmlFor={id}>{rotulo}</label>
      <div>
        <input
          className="entrada" id={id} type="text" inputMode={emEuros ? "decimal" : "numeric"} autoComplete="off" maxLength={30} value={valor}
          onChange={(e) => aoMudar(e.target.value)} aria-invalid={Boolean(problema)} aria-describedby={problema && `${id}-falta`}
        />
        {emEuros && <span aria-hidden="true">€</span>}
      </div>
      <Falta id={`${id}-falta`}>{problema}</Falta>
    </div>
  );
}

type DeLista = {
  campo: string;
  /** O que a lista é, para completar "Tirar X de ...". */
  rotulo: string;
  adicionar: string;
  vazio: string;
  nomes: string[];
  conhecidos: string[];
  escreve: (nome: string) => string;
  /** Com isto, vale também um nome que ninguém conhece ainda. */
  novo?: (escrito: string) => string;
  aoMudar: (nomes: string[]) => void;
};

const SUGESTOES = 5;

/** Nomes com um botão de tirar, e um campo para adicionar. */
export function ListaDeNomes({ campo, rotulo, adicionar, vazio, nomes, conhecidos, escreve, novo, aoMudar }: DeLista) {
  const id = useId();
  const problema = useProblema(campo);
  const mexeu = useRef(false);

  // O botão de tirar some com o nome, e o campo recomeça vazio: sem isto, quem usa o teclado voltaria ao começo da página.
  useEffect(() => {
    if (mexeu.current) document.getElementById(id)?.focus();
  }, [id, nomes]);

  function muda(novos: string[]) {
    mexeu.current = true;
    aoMudar(novos);
  }

  async function procura(texto: string): Promise<Sugestao[]> {
    const escrito = semEnfeite(texto);
    // Vale o nome da tela e também o do arquivo, que é o do Keycloak.
    const parecidos = conhecidos.filter((n) => !nomes.includes(n) && [escreve(n), n].some((nome) => semEnfeite(nome).includes(escrito)));
    const achados = parecidos.slice(0, SUGESTOES).map((n) => ({ chave: n, nome: escreve(n), detalhe: "" }));
    const codigo = novo?.(texto);
    if (!codigo || nomes.includes(codigo) || conhecidos.includes(codigo)) return achados;
    return [...achados.slice(0, SUGESTOES - 1), { chave: codigo, nome: codigo, detalhe: "nome novo" }];
  }

  return (
    <div className="nomes">
      {nomes.length > 0 && (
        <ul>
          {nomes.map((n) => (
            <li key={n}>
              {escreve(n)}
              <button type="button" aria-label={`Tirar ${escreve(n)} de ${rotulo}`} onClick={() => muda(nomes.filter((outro) => outro !== n))}>
                <svg viewBox="0 0 16 16" aria-hidden="true"><path d="M4.5 4.5l7 7M11.5 4.5l-7 7" /></svg>
              </button>
            </li>
          ))}
        </ul>
      )}
      <label className="so-leitor" htmlFor={id}>{adicionar}</label>
      <CampoDeNomes
        key={nomes.join("\n")} id={id} rotulo={adicionar} vazio={vazio} valor="" nada="Nada com este nome" procura={procura}
        aoEscolher={(chave) => chave && muda([...nomes, chave])} invalido={Boolean(problema)} descricao={problema && `${id}-falta`}
      />
      <Falta id={`${id}-falta`}>{problema}</Falta>
    </div>
  );
}

type DeEscolha = { campo: string; rotulo: string; valor: string; opcoes: string[]; escreve: (nome: string) => string; aoMudar: (valor: string) => void };

/** Uma equipe entre as que existem. A que foi apagada continua escrita, para a pessoa ver o que falta trocar. */
export function EscolhaDeEquipe({ campo, rotulo, valor, opcoes, escreve, aoMudar }: DeEscolha) {
  const id = useId();
  const problema = useProblema(campo);
  return (
    <div className="campo">
      <label htmlFor={id}>{rotulo}</label>
      <div className="escolha">
        <select id={id} value={valor} onChange={(e) => aoMudar(e.target.value)} aria-invalid={Boolean(problema)} aria-describedby={problema && `${id}-falta`}>
          {!valor && <option value="">Escolha a equipe</option>}
          {valor && !opcoes.includes(valor) && <option value={valor}>{escreve(valor)} (apagada)</option>}
          {opcoes.map((o) => <option key={o} value={o}>{escreve(o)}</option>)}
        </select>
        <svg viewBox="0 0 16 16" aria-hidden="true"><path d="M4 6.5 8 10.5 12 6.5" /></svg>
      </div>
      <Falta id={`${id}-falta`}>{problema}</Falta>
    </div>
  );
}
