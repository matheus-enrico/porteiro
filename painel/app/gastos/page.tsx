import type { Metadata } from "next";
import { FiltrosDosGastos } from "@/components/FiltrosDosGastos";
import { Paginas } from "@/components/Paginas";
import { Aviso } from "@/components/Recado";
import { TabelaDosGastos } from "@/components/TabelaDosGastos";
import { Topo } from "@/components/Topo";
import { milhares } from "@/lib/assistente";
import { enderecoDosGastos, filtrosDosGastos, perguntaDosGastos, type FiltrosDosGastos as Filtros, type PaginaDeGastos } from "@/lib/gastos";
import type { Pergunta } from "@/lib/historico";
import { lerEu, lerGastos } from "@/lib/servidor/central";
import { fraseDaFalha, recusa } from "@/lib/servidor/recusa";

export const metadata: Metadata = { title: "Gastos, Porteiro" };

const deQuantas = (pessoas: number) => {
  if (pessoas === 0) return "tokens hoje: ninguém usou o assistente";
  return pessoas === 1 ? "tokens hoje, de 1 pessoa" : `tokens hoje, de ${milhares(pessoas)} pessoas`;
};

const Hoje = ({ dados: { hoje, teto } }: { dados: PaginaDeGastos }) => (
  <section className="hoje escuro" aria-label="Hoje">
    <p><b>{milhares(hoje.tokens)}</b> <span>{deQuantas(hoje.pessoas)}</span></p>
    <p className="limite"><b>{milhares(teto)}</b> <span>é o teto de cada pessoa por dia</span></p>
  </section>
);

function Conteudo({ filtros, dados }: { filtros: Filtros; dados: PaginaDeGastos }) {
  const { linhas, mais, teto } = dados;
  const nomeDaPessoa = linhas.find((l) => l.pessoa === filtros.pessoa)?.nome ?? filtros.pessoa;
  return (
    <main>
      <div className="abre"><h1>Gastos</h1></div>
      <Hoje dados={dados} />
      <FiltrosDosGastos filtros={filtros} nomeDaPessoa={nomeDaPessoa} />
      <div className="registro">
        {linhas.length ? <TabelaDosGastos linhas={linhas} teto={teto} /> : <div className="nada"><p>Ninguém usou o assistente neste período</p></div>}
        {(filtros.pagina > 1 || mais) && <Paginas pagina={filtros.pagina} mais={mais} endereco={(pagina) => enderecoDosGastos(filtros, { pagina })} />}
      </div>
    </main>
  );
}

export default async function Gastos({ searchParams }: { searchParams: Promise<Pergunta> }) {
  const filtros = filtrosDosGastos(await searchParams);
  const [eu, lido] = await Promise.all([lerEu(), lerGastos(perguntaDosGastos(filtros))]);
  if (lido.tipo !== "ok") recusa(lido.tipo);
  return (
    <div className="tela">
      <Topo quem={eu.tipo === "ok" ? eu.dados : undefined} atual="gastos" />
      {lido.tipo === "ok" ? <Conteudo filtros={filtros} dados={lido.dados} /> : (
        <>
          <Aviso tentar={enderecoDosGastos(filtros, { pagina: filtros.pagina })}>{fraseDaFalha(lido.tipo)}</Aviso>
          <main><div className="abre"><h1>Gastos</h1></div></main>
        </>
      )}
    </div>
  );
}
