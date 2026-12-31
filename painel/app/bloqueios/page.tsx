import type { Metadata } from "next";
import { Bloqueios } from "@/components/Bloqueios";
import { Aviso } from "@/components/Recado";
import { Topo } from "@/components/Topo";
import { paginaDe } from "@/lib/aprovacoes";
import { enderecoDosBloqueios } from "@/lib/bloqueios";
import type { Pergunta } from "@/lib/historico";
import { lerBloqueios, lerEu } from "@/lib/servidor/central";
import { fraseDaFalha, recusa } from "@/lib/servidor/recusa";

export const metadata: Metadata = { title: "Bloqueios, Porteiro" };

export default async function TelaDeBloqueios({ searchParams }: { searchParams: Promise<Pergunta> }) {
  const pagina = paginaDe((await searchParams).pagina);
  const [eu, lido] = await Promise.all([lerEu(), lerBloqueios(pagina)]);
  if (lido.tipo !== "ok") recusa(lido.tipo);
  return (
    <div className="tela">
      <Topo quem={eu.tipo === "ok" ? eu.dados : undefined} atual="bloqueios" />
      {lido.tipo === "ok" ? <Bloqueios dados={lido.dados} pagina={pagina} /> : (
        <>
          <Aviso tentar={enderecoDosBloqueios(pagina)}>{fraseDaFalha(lido.tipo)}</Aviso>
          <main><div className="abre"><h1>Bloqueios</h1></div></main>
        </>
      )}
    </div>
  );
}
