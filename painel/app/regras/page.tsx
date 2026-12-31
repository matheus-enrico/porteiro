import type { Metadata } from "next";
import { Aviso } from "@/components/Recado";
import { Regras } from "@/components/Regras";
import { Topo } from "@/components/Topo";
import { VersoesDasRegras } from "@/components/VersoesDasRegras";
import { paginaDe } from "@/lib/aprovacoes";
import type { Pergunta } from "@/lib/historico";
import { enderecoDasRegras } from "@/lib/regras";
import { lerEu, lerRegras, lerVersoes } from "@/lib/servidor/central";
import { fraseDaFalha, recusa } from "@/lib/servidor/recusa";

export const metadata: Metadata = { title: "Regras, Porteiro" };

export default async function TelaDeRegras({ searchParams }: { searchParams: Promise<Pergunta> }) {
  const pagina = paginaDe((await searchParams).pagina);
  const [eu, regras, versoes] = await Promise.all([lerEu(), lerRegras(), lerVersoes(pagina)]);
  if (regras.tipo !== "ok") recusa(regras.tipo);
  return (
    <div className="tela">
      <Topo quem={eu.tipo === "ok" ? eu.dados : undefined} atual="regras" />
      {regras.tipo === "ok" ? (
        <Regras dados={regras.dados}>
          {versoes.tipo === "ok" ? <VersoesDasRegras dados={versoes.dados} pagina={pagina} /> : <p>Não deu para ler as mudanças anteriores. Tente de novo.</p>}
        </Regras>
      ) : (
        <>
          <Aviso tentar={enderecoDasRegras(pagina)}>{fraseDaFalha(regras.tipo)}</Aviso>
          <main className="regras"><div className="abre"><h1>Regras</h1></div></main>
        </>
      )}
    </div>
  );
}
