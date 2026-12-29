"use client";

import { useId, useRef, useState, type KeyboardEvent } from "react";

export type Sugestao = { chave: string; nome: string; detalhe: string };
type Props = {
  rotulo: string;
  vazio: string;
  /** O nome já escolhido. */
  valor: string;
  procura: (texto: string) => Promise<Sugestao[]>;
  /** Recebe a chave e o nome, ou nada quando a pessoa apaga o campo. */
  aoEscolher: (chave: string, nome: string) => void;
  /** Para quando um nome trocado pela metade não pode valer pelo que estava escolhido antes. */
  aoEscrever?: () => void;
  nada?: string;
  /** Com id, quem usa põe um <label> à vista. */
  id?: string;
  descricao?: string;
  invalido?: boolean;
};

const PAUSA = 120;

/** Escreve-se o nome, e o servidor sugere até 5. A lista completa nunca chega ao navegador. */
export function CampoDeNomes({ rotulo, vazio, valor, procura, aoEscolher, aoEscrever, nada = "Ninguém com este nome", id: idDoCampo, descricao, invalido }: Props) {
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
    aoEscrever?.();
    const minha = vez.current;
    if (escrito.trim()) espera.current = setTimeout(() => busca(escrito.trim(), minha), PAUSA);
  }

  function escolhe(sugestao: Sugestao) {
    fecha();
    setTexto(sugestao.nome);
    aoEscolher(sugestao.chave, sugestao.nome);
  }

  /** Nome escrito pela metade não é filtro: volta o que valia. */
  function sai() {
    fecha();
    if (texto.trim()) setTexto(valor);
    else if (valor) aoEscolher("", "");
  }

  function anda(passo: number) {
    const quantos = achados?.length ?? 0;
    if (quantos) setMarcado((marcado + passo + quantos) % quantos);
  }

  function confirma() {
    if (achados?.length) escolhe(achados[marcado]);
    else if (!texto.trim() && valor) aoEscolher("", "");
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
        className="entrada" type="text" role="combobox" autoComplete="off" maxLength={100} placeholder={vazio} value={texto}
        id={idDoCampo} aria-label={idDoCampo ? undefined : rotulo} aria-describedby={descricao} aria-invalid={invalido}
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
      {achados?.length === 0 && <p className="lista" role="status">{falhou ? "Não deu para procurar" : nada}</p>}
    </div>
  );
}
