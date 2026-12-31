import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { Conversa } from "@/components/Conversa";
import { Aviso } from "@/components/Recado";
import { Topo } from "@/components/Topo";
import type { Conversa as Dita, GastoDeHoje } from "@/lib/assistente";
import type { Pergunta } from "@/lib/historico";
import { lerConversa } from "@/lib/servidor/assistente";
import { lerEu, lerGastoDeHoje, type Lido, type Recusa } from "@/lib/servidor/central";
import { fraseDaFalha, recusa } from "@/lib/servidor/recusa";

export const metadata: Metadata = { title: "Assistente, Porteiro" };

const ForaDoAr = ({ falha: { tipo, detalhe } }: { falha: Recusa }) => (
  <>
    <Aviso tentar="/assistente">{detalhe ?? fraseDaFalha(tipo)}</Aviso>
    <main className="assistente"><div className="abre"><h1>Assistente</h1></div></main>
  </>
);

function Conteudo({ hoje, conversa }: { hoje: Lido<GastoDeHoje>; conversa: Lido<Dita> }) {
  if (hoje.tipo !== "ok") return <ForaDoAr falha={hoje} />;
  if (conversa.tipo === "ok") return <Conversa inicial={conversa.dados} hojeAoAbrir={hoje.dados} />;
  // A central deixou abrir a tela, e quem recusou foi o assistente: a IA, ou o que ela faz, está bloqueada.
  if (conversa.tipo === "sem-permissao") return <Conversa inicial={{ mensagens: [], demonstracao: null }} hojeAoAbrir={hoje.dados} recusa={conversa.detalhe} />;
  return <ForaDoAr falha={conversa} />;
}

export default async function TelaDoAssistente({ searchParams }: { searchParams: Promise<Pergunta> }) {
  const { login } = await searchParams;
  // Quem diz se a pessoa tem esta tela é a central. Só depois se fala com o assistente.
  const [eu, hoje] = await Promise.all([lerEu(), lerGastoDeHoje()]);
  if (hoje.tipo !== "ok") recusa(hoje.tipo);
  let conversa: Lido<Dita> = await lerConversa();
  if (conversa.tipo === "sem-cracha") {
    if (login !== "fora") redirect("/assistente/entrar");
    conversa = { tipo: "login-fora" };
  }
  if (conversa.tipo === "sem-sessao" || conversa.tipo === "bloqueada") recusa(conversa.tipo);
  return (
    <div className="tela">
      <Topo quem={eu.tipo === "ok" ? eu.dados : undefined} atual="assistente" />
      <Conteudo hoje={hoje} conversa={conversa} />
    </div>
  );
}
