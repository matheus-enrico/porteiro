import type { Metadata } from "next";
import { Fila } from "@/components/Fila";
import { Aviso } from "@/components/Recado";
import { Topo } from "@/components/Topo";
import { enderecoDaPagina, paginaDe } from "@/lib/aprovacoes";
import type { Pergunta } from "@/lib/historico";
import { lerEu, lerSolicitacoes } from "@/lib/servidor/central";
import { fraseDaFalha, recusa } from "@/lib/servidor/recusa";

export const metadata: Metadata = { title: "Aprovações, Porteiro" };

export default async function Aprovacoes({ searchParams }: { searchParams: Promise<Pergunta> }) {
  const pagina = paginaDe((await searchParams).pagina);
  const [eu, lido] = await Promise.all([lerEu(), lerSolicitacoes(pagina)]);
  if (lido.tipo !== "ok") recusa(lido.tipo);
  const quem = eu.tipo === "ok" ? eu.dados : undefined;
  return (
    <div className="tela">
      <Topo quem={quem} atual="aprovacoes" />
      {lido.tipo === "ok" ? <Fila key={pagina} inicial={lido.dados} pagina={pagina} eu={quem?.pessoa ?? ""} /> : (
        <>
          <Aviso tentar={enderecoDaPagina(pagina)}>{fraseDaFalha(lido.tipo)}</Aviso>
          <main><div className="abre"><h1>Aprovações</h1></div></main>
        </>
      )}
    </div>
  );
}
