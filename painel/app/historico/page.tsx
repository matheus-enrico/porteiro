import type { Metadata } from "next";
import Link from "next/link";
import { forbidden, redirect } from "next/navigation";
import { Chamada } from "@/components/Chamada";
import { FiltrosDoHistorico } from "@/components/FiltrosDoHistorico";
import { Aviso } from "@/components/Recado";
import { Registro } from "@/components/Registro";
import { DE_INICIO, TabelaDoHistorico } from "@/components/TabelaDoHistorico";
import { Topo } from "@/components/Topo";
import { endereco, filtrosDe, perguntaDe, type Filtros, type PaginaDoHistorico, type Pergunta } from "@/lib/historico";
import { lerCaminho, lerEu, lerHistorico, type Falha } from "@/lib/servidor/central";

export const metadata: Metadata = { title: "Histórico, Porteiro" };

function Paginas({ filtros, lido: { linhas, maisNovas, maisAntigas } }: { filtros: Filtros; lido: PaginaDoHistorico }) {
  const pagina = maisNovas ? filtros.pagina : 1;
  // Sem linhas não há de onde continuar: volta ao começo.
  const novas = linhas.length ? { depois: linhas[0].id, pagina: Math.max(1, pagina - 1) } : {};
  const antigas = { antes: linhas.at(-1)?.id, pagina: pagina + 1 };
  const botao = (nome: string, ligado: boolean, lugar: Partial<Filtros>) => ligado
    ? <Link className="bt bt-nao" href={endereco(filtros, lugar)} prefetch={false}>{nome}</Link>
    : <button type="button" className="bt bt-nao" disabled>{nome}</button>;
  return (
    <div className="pe">
      <span>Página {pagina}</span>
      <div>{botao("Mais novas", maisNovas, novas)}{botao("Mais antigas", maisAntigas, antigas)}</div>
    </div>
  );
}

const Vazio = () => (
  <div className="nada">
    <p>Nada com estes filtros</p>
    <Link className="bt bt-nao" href="/historico" prefetch={false}>Limpar filtros</Link>
  </div>
);

async function Mesa({ filtros, lido }: { filtros: Filtros; lido: PaginaDoHistorico }) {
  const { linhas, fuso } = lido;
  const escolhida = filtros.linha ?? linhas[0]?.id;
  const caminho = escolhida ? await lerCaminho(escolhida) : undefined;
  const etapas = caminho?.tipo === "ok" ? caminho.dados : undefined;
  return (
    <div className="mesa">
      <Registro
        key={endereco(filtros, { linha: undefined }, true)} escondidas={linhas.length - DE_INICIO} pe={<Paginas filtros={filtros} lido={lido} />}
        tabela={linhas.length ? <TabelaDoHistorico {...{ linhas, filtros, fuso, escolhida, etapas }} /> : <Vazio />}
      />
      {escolhida && (
        <aside className="detalhe escuro" aria-label="Chamada escolhida">
          {etapas ? <Chamada etapas={etapas} fuso={fuso} /> : <p>Não deu para abrir esta chamada. Escolha outra ou tente de novo.</p>}
        </aside>
      )}
    </div>
  );
}

/** A central decidiu que esta pessoa não vê a tela: não há o que montar. */
function recusa(tipo: Falha) {
  if (tipo === "sem-sessao") redirect("/");
  if (tipo === "bloqueada") redirect("/?acesso=bloqueado");
  if (tipo === "sem-permissao") forbidden();
}

function ForaDoAr({ tipo, filtros }: { tipo: Falha; filtros: Filtros }) {
  return (
    <>
      <Aviso tentar={endereco(filtros, {}, true)}>{tipo === "login-fora" ? "Login fora do ar" : "Sistema fora do ar, tente de novo"}</Aviso>
      <main><div className="abre"><h1>Histórico</h1></div></main>
    </>
  );
}

async function Conteudo({ filtros, lido }: { filtros: Filtros; lido: PaginaDoHistorico }) {
  const nomeDaPessoa = lido.linhas.find((l) => l.pessoa === filtros.pessoa)?.nome ?? filtros.pessoa;
  return (
    <main>
      <div className="abre abre-filtros">
        <h1>Histórico</h1>
        <FiltrosDoHistorico filtros={filtros} nomeDaPessoa={nomeDaPessoa} ias={lido.ias} ferramentas={lido.ferramentas} />
      </div>
      {await Mesa({ filtros, lido })}
    </main>
  );
}

export default async function Historico({ searchParams }: { searchParams: Promise<Pergunta> }) {
  const filtros = filtrosDe(await searchParams);
  const [eu, lido] = await Promise.all([lerEu(), lerHistorico(perguntaDe(filtros))]);
  if (lido.tipo !== "ok") recusa(lido.tipo);
  return (
    <div className="tela">
      <Topo quem={eu.tipo === "ok" ? eu.dados : undefined} />
      {lido.tipo === "ok" ? await Conteudo({ filtros, lido: lido.dados }) : <ForaDoAr tipo={lido.tipo} filtros={filtros} />}
    </div>
  );
}
