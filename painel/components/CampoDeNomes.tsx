"use client";

import { useId, useRef, useState, type KeyboardEvent } from "react";

export type Sugestao = { chave: string; nome: string; detalhe: string };
type Props = {
  rotulo: string;
  vazio: string;
  /** O nome já escolhido. */
  valor: string;
  procura: (texto: string) => Promise<Sugestao[]>;
  /** Recebe a chave, ou nada quando a pessoa apaga o campo. */
  aoEscolher: (chave: string) => void;
};

const PAUSA = 120;

/** Escreve-se o nome, e o servidor sugere até 5. A lista completa nunca chega ao navegador. */
export function CampoDeNomes({ rotulo, vazio, valor, procura, aoEscolher }: Props) {
  const id = useId();
  const [texto, setTexto] = useState(valor);
  const [achados, setAchados] = useState<Sugestao[] | null>(null);
  const [marcado, setMarcado] = useState(0);
  const [falhou, setFalhou] = useState(false);
  const espera = useRef<ReturnType<typeof setTimeout>>(undefined);
  const vez = useRef(0);

  function fecha() {
    clearTimeout(espera.current);
    vez.current += 1;
    setAchados(null);
  }

  async function busca(escrito: string, minha: number) {
    const resultado = await procura(escrito).catch(() => null);
    // Uma resposta atrasada não pode trocar a lista de quem já escreveu mais.
    if (minha !== vez.current) return;
    setFalhou(resultado === null);
    setMarcado(0);
    setAchados(resultado ?? []);
  }

  function escreve(escrito: string) {
    fecha();
    setTexto(escrito);
    const minha = vez.current;
    if (escrito.trim()) espera.current = setTimeout(() => busca(escrito.trim(), minha), PAUSA);
  }

  function escolhe(sugestao: Sugestao) {
    fecha();
    setTexto(sugestao.nome);
    aoEscolher(sugestao.chave);
  }

  /** Nome escrito pela metade não é filtro: volta o que valia. */
  function sai() {
    fecha();
    if (texto.trim()) setTexto(valor);
    else if (valor) aoEscolher("");
  }

  function anda(passo: number) {
    const quantos = achados?.length ?? 0;
    if (quantos) setMarcado((marcado + passo + quantos) % quantos);
  }

  function confirma() {
    if (achados?.length) escolhe(achados[marcado]);
    else if (!texto.trim() && valor) aoEscolher("");
  }

  function desiste() {
    fecha();
    setTexto(valor);
  }

  const teclas: Record<string, () => void> = { ArrowDown: () => anda(1), ArrowUp: () => anda(-1), Enter: confirma, Escape: desiste };

  function tecla(evento: KeyboardEvent) {
    if (!Object.hasOwn(teclas, evento.key)) return;
    evento.preventDefault();
    teclas[evento.key]();
  }

  return (
    <div className="sugere">
      <input
        className="entrada" type="text" role="combobox" autoComplete="off" maxLength={100} placeholder={vazio} aria-label={rotulo} value={texto}
        aria-autocomplete="list" aria-expanded={achados !== null} aria-controls={`${id}-lista`}
        aria-activedescendant={achados?.length ? `${id}-${marcado}` : undefined}
        onChange={(e) => escreve(e.target.value)} onKeyDown={tecla} onBlur={sai}
      />
      {achados !== null && achados.length > 0 && (
        <ul className="lista" role="listbox" id={`${id}-lista`} aria-label={rotulo}>
          {achados.map((s, i) => (
            <li
              key={s.chave} id={`${id}-${i}`} role="option" aria-selected={i === marcado}
              onMouseDown={(e) => e.preventDefault()} onClick={() => escolhe(s)}
            >
              {s.nome}
              <span className="fraco">{s.detalhe}</span>
            </li>
          ))}
        </ul>
      )}
      {achados?.length === 0 && <p className="lista" role="status">{falhou ? "Não deu para procurar" : "Ninguém com este nome"}</p>}
    </div>
  );
}
