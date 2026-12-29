import { redirect } from "next/navigation";
import { Aviso, Recado } from "@/components/Recado";
import { Topo } from "@/components/Topo";
import { naTabela, type Eu, type Pergunta } from "@/lib/historico";
import { lerEu, type Falha } from "@/lib/servidor/central";
import { fraseDaFalha } from "@/lib/servidor/recusa";

const LOGIN: Record<string, string> = { fora: "Login fora do ar. Tente entrar de novo daqui a pouco.", recusado: "O login não terminou. Entre de novo." };

function Entrar({ login }: { login?: string }) {
  return (
    <div className="tela">
      <Topo />
      {login && <Aviso>{login}</Aviso>}
      <Recado titulo="Entre para continuar">
        <p>O painel mostra o que cada IA pediu, o que foi decidido e por quê.</p>
        {/* Não é um Link: o login sai do painel, e o Next não pode buscá-lo antes da hora. */}
        <a className="bt bt-sim" href="/entrar">Entrar</a>
      </Recado>
    </div>
  );
}

function SemTela({ eu }: { eu: Eu }) {
  const espera = eu.telas.length > 0;
  return (
    <div className="tela">
      <Topo quem={eu} />
      <Recado titulo={espera ? "A sua tela ainda não está pronta" : "Sem telas nesta versão"}>
        {eu.aviso && <p>O login funcionou, mas {eu.aviso}. Fale com a segurança.</p>}
        {!eu.aviso && <p>{espera ? "Ela chega numa próxima versão." : "A sua equipe usa o Porteiro pela IA. O painel não tem nada para você fazer aqui."}</p>}
      </Recado>
    </div>
  );
}

function Problema({ tipo }: { tipo: Falha }) {
  return (
    <div className="tela">
      <Topo />
      <Aviso tentar="/">{fraseDaFalha(tipo)}</Aviso>
    </div>
  );
}

const Bloqueada = () => (
  <div className="tela">
    <Topo />
    <Recado titulo="Acesso bloqueado"><p>A segurança bloqueou o seu acesso. Fale com ela para saber o motivo.</p></Recado>
  </div>
);

export default async function Inicio({ searchParams }: { searchParams: Promise<Pergunta> }) {
  const { login, acesso } = await searchParams;
  const eu = await lerEu();
  if (eu.tipo === "bloqueada" || (eu.tipo === "sem-sessao" && acesso === "bloqueado")) return <Bloqueada />;
  if (eu.tipo === "sem-sessao") return <Entrar login={typeof login === "string" ? naTabela(LOGIN, login) : undefined} />;
  if (eu.tipo !== "ok") return <Problema tipo={eu.tipo} />;
  if (eu.dados.telas.includes("aprovacoes")) redirect("/aprovacoes");
  if (eu.dados.telas.includes("historico")) redirect("/historico");
  return <SemTela eu={eu.dados} />;
}
