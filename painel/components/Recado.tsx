import type { ReactNode } from "react";

/** O bloco em destaque quando não há nada a fazer na tela: um título grande e uma frase. */
export function Recado({ titulo, children }: { titulo: string; children: ReactNode }) {
  return (
    <main className="vazia escuro">
      <div>
        <h1>{titulo}</h1>
        <div className="recado">{children}</div>
      </div>
    </main>
  );
}

export function Aviso({ children, tentar }: { children: ReactNode; tentar?: string }) {
  return (
    <div className="aviso" role="alert">
      <p>{children}</p>
      {tentar && <a className="bt bt-nao" href={tentar}>Tentar de novo</a>}
    </div>
  );
}
