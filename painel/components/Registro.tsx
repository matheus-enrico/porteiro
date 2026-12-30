"use client";

import { useState, type ReactNode } from "react";

/** A folha da tabela. No celular, as linhas além das primeiras só aparecem quando a pessoa pede. */
export function Registro({ tabela, pe, escondidas }: { tabela: ReactNode; pe: ReactNode; escondidas: number }) {
  const [todas, setTodas] = useState(false);
  return (
    <div className={todas ? "registro todas" : "registro"}>
      <div className="rola" tabIndex={0} role="region" aria-label="Linhas do histórico">{tabela}</div>
      {escondidas > 0 && !todas && (
        <button type="button" className="bt bt-nao mais" onClick={() => setTodas(true)}>Mostrar as outras {escondidas} desta página</button>
      )}
      {pe}
    </div>
  );
}
