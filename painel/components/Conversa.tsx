"use client";

import { useEffect, useRef, useState, type KeyboardEvent, type RefObject } from "react";
import { usadoHoje, type Conversa as Dita, type GastoDeHoje } from "@/lib/assistente";
import { Fala } from "./Fala";
import { Aviso } from "./Recado";
import { useConversa } from "./useConversa";

const TEXTO_MAXIMO = 1000;
const EXEMPLOS = ["Consulte o pedido 120", "Reembolse 50 € do pedido 120, motivo: veio com defeito", "Como está a minha solicitação?"];

const Vazia = ({ aoEscolher }: { aoEscolher: (exemplo: string) => void }) => (
  <section className="vazia escuro" aria-labelledby="vazia">
    <div>
      <h2 id="vazia">O que você precisa?</h2>
      <div className="recado">
        <p>Peça com as suas palavras. O que for feito aparece separado do que a IA escreve.</p>
        <ul className="exemplos">
          {EXEMPLOS.map((e) => <li key={e}><button type="button" className="bt bt-nao" onClick={() => aoEscolher(e)}>{e}</button></li>)}
        </ul>
      </div>
    </div>
  </section>
);

type DoCampo = { campo: RefObject<HTMLTextAreaElement | null>; texto: string; respondendo: boolean; aoEscrever: (texto: string) => void; aoEnviar: () => void };

function Escrever({ campo, texto, respondendo, aoEscrever, aoEnviar }: DoCampo) {
  function tecla(evento: KeyboardEvent) {
    // Enter que escolhe uma letra composta, como em japonês, ainda não é para enviar.
    if (evento.key !== "Enter" || evento.shiftKey || evento.nativeEvent.isComposing) return;
    evento.preventDefault();
    aoEnviar();
  }
  return (
    <form
      onSubmit={(e) => {
        e.preventDefault();
        aoEnviar();
      }}
    >
      <label className="so-leitor" htmlFor="mensagem">Mensagem para o assistente</label>
      <textarea
        className="entrada" id="mensagem" ref={campo} rows={1} maxLength={TEXTO_MAXIMO} placeholder="Escreva o que precisa" value={texto}
        readOnly={respondendo} onChange={(e) => aoEscrever(e.target.value)} onKeyDown={tecla}
      />
      <button type="submit" className="bt bt-sim" disabled={respondendo}>{respondendo ? "Respondendo" : "Enviar"}</button>
    </form>
  );
}

export function Conversa({ inicial, hojeAoAbrir, recusa }: { inicial: Dita; hojeAoAbrir: GastoDeHoje; recusa?: string }) {
  const { mensagens, demonstracao, hoje, recado, respondendo, envia, limpa } = useConversa(inicial, hojeAoAbrir, recusa);
  const [texto, setTexto] = useState("");
  const campo = useRef<HTMLTextAreaElement>(null);
  const fim = useRef<HTMLDivElement>(null);
  const todas = mensagens.flatMap((m) => m.feito);

  // O que acabou de chegar fica à vista, acima do campo.
  useEffect(() => {
    if (mensagens.length) fim.current?.scrollIntoView?.({ block: "end" });
  }, [mensagens]);

  async function manda() {
    const escrito = texto.trim();
    if (!escrito || respondendo) return;
    setTexto("");
    if (!(await envia(escrito))) setTexto(escrito);
  }

  async function recomeca() {
    await limpa();
    campo.current?.focus();
  }

  function preenche(exemplo: string) {
    setTexto(exemplo);
    campo.current?.focus();
  }

  return (
    <main className="assistente">
      <div className="abre">
        <h1>Assistente</h1>
        {mensagens.length > 0 && <button type="button" className="bt bt-nao" disabled={respondendo} onClick={recomeca}>Começar de novo</button>}
        <p className="fraco">{usadoHoje(hoje)}</p>
      </div>
      {demonstracao && <Aviso calmo>Modelo de demonstração: ele só entende consultar um pedido, pedir um reembolso e ver uma solicitação.</Aviso>}
      <div role="log" aria-label="Conversa">
        <ol className="conversa">{mensagens.map((m) => <Fala key={m.id} mensagem={m} todas={todas} />)}</ol>
      </div>
      {mensagens.length === 0 && <Vazia aoEscolher={preenche} />}
      <div ref={fim} className="fim-da-conversa" />
      <div className="escrever">
        {recado && <Aviso>{recado}</Aviso>}
        <Escrever campo={campo} texto={texto} respondendo={respondendo} aoEscrever={setTexto} aoEnviar={manda} />
      </div>
    </main>
  );
}
