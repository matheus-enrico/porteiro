import type { ReactNode } from "react";
import { INICIO } from "@/lib/telas";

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

/** Não é um Link: do início, a pessoa pode ir ao assistente, que passa pelo Keycloak, e o Next não segue até lá. */
export const AoInicio = () => <a className="bt bt-nao" href={INICIO}>Ir para o início</a>;

/** `calmo` é para o que deu certo: quem ouve a tela não é interrompido. */
export function Aviso({ children, tentar, calmo }: { children: ReactNode; tentar?: string; calmo?: boolean }) {
  return (
    <div className="aviso" role={calmo ? "status" : "alert"}>
      <p>{children}</p>
      {tentar && <a className="bt bt-nao" href={tentar}>Tentar de novo</a>}
    </div>
  );
}
