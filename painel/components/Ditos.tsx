"use client";

import { useEffect, useRef } from "react";
import { Aviso } from "./Recado";

export type Dito = { frase: string; certo: boolean };

/** O que acabou de acontecer. O botão some junto com o que foi resolvido: quem usa teclado, ou o celular, é levado até aqui. */
export function Ditos({ dito, fora, tentar }: { dito?: Dito; fora?: string; tentar?: string }) {
  const lugar = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if (dito) lugar.current?.focus();
  }, [dito]);
  return (
    <div ref={lugar} tabIndex={-1} className="ditos">
      {dito && <Aviso calmo={dito.certo}>{dito.frase}</Aviso>}
      {fora && fora !== dito?.frase && <Aviso tentar={tentar}>{fora}</Aviso>}
    </div>
  );
}
