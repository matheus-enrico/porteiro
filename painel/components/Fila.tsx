"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useCallback, useEffect, useRef, useState, type ReactNode } from "react";
import { comoAcabou, enderecoDaPagina, tempoQueResta, type PaginaDeSolicitacoes, type Solicitacao } from "@/lib/aprovacoes";
import { dinheiro } from "@/lib/historico";
import { Aviso, Recado } from "./Recado";
import { FaixaDaSolicitacao, Relogio, type Resolve } from "./Solicitacao";

const OLHA_A_CADA = 15_000;
/** Logo depois de a fila mudar de lugar, o clique pode ter sido para a que estava ali antes. */
const DEPOIS_DE_MUDAR = 600;
const FORA = "Sistema fora do ar, tente de novo";

const ids = (dados: PaginaDeSolicitacoes) => dados.solicitacoes.map((s) => s.id).join();

type Dito = { frase: string; certo: boolean };

/** O relógio da central, contado daqui para a frente. O do computador da pessoa pode estar errado. */
function useAgora(agora: string) {
  const [relogio, setRelogio] = useState({ agora, passou: 0 });
  useEffect(() => {
    const inicio = Date.now();
    const id = setInterval(() => setRelogio({ agora, passou: Date.now() - inicio }), 1000);
    return () => clearInterval(id);
  }, [agora]);
  return Date.parse(agora) + (relogio.agora === agora ? relogio.passou : 0);
}

/** Quem perdeu a sessão ou foi bloqueado não fica olhando uma tela que já não é dele. */
const SAIDAS: Record<string, string> = { "sem-sessao": "/", bloqueada: "/?acesso=bloqueado" };

type Volta = { certo: boolean; saida?: string; frase: string; lido?: unknown };

/** Fala com o painel. Sem resposta, ou com uma que não se lê, é como fora do ar. */
async function pergunta(endereco: string, opcoes?: RequestInit): Promise<Volta> {
  try {
    const resposta = await fetch(endereco, opcoes);
    const lido = await resposta.json();
    return { certo: resposta.ok, saida: SAIDAS[lido.erro], frase: lido.mensagem ?? FORA, lido };
  } catch {
    return { certo: false, frase: FORA };
  }
}

function useFila(inicial: PaginaDeSolicitacoes, pagina: number) {
  const router = useRouter();
  const [dados, setDados] = useState(inicial);
  const [fora, setFora] = useState<string>();
  const [dito, setDito] = useState<Dito>();
  const vez = useRef(0);
  const ordem = useRef(ids(inicial));
  const mudouEm = useRef(0);

  const atualiza = useCallback(async () => {
    const minha = ++vez.current;
    const { certo, saida, frase, lido } = await pergunta(`/aprovacoes/lista?pagina=${pagina}`);
    // Uma resposta atrasada não pode trazer de volta o que já foi resolvido.
    if (minha !== vez.current) return;
    if (saida) return router.replace(saida);
    if (!certo) return setFora(frase);
    const novos = lido as PaginaDeSolicitacoes;
    const nova = ids(novos);
    if (nova !== ordem.current) mudouEm.current = Date.now();
    ordem.current = nova;
    setFora(undefined);
    setDados(novos);
  }, [pagina, router]);

  useEffect(() => {
    const olha = () => {
      if (document.visibilityState === "visible") void atualiza();
    };
    const id = setInterval(olha, OLHA_A_CADA);
    document.addEventListener("visibilitychange", olha);
    return () => {
      clearInterval(id);
      document.removeEventListener("visibilitychange", olha);
    };
  }, [atualiza]);

  const resolve: Resolve = async (id, acao, motivo) => {
    if (Date.now() - mudouEm.current < DEPOIS_DE_MUDAR) return;
    setDito(undefined);
    const { certo, saida, frase } = await pergunta(`/aprovacoes/${id}/${acao}`, { method: "POST", body: motivo ? JSON.stringify({ motivo }) : undefined });
    if (saida) return router.replace(saida);
    setDito({ certo, frase });
    await atualiza();
  };

  return { dados, fora, dito, atualiza, resolve };
}

/** A fila inteira, resumida, antes da primeira decisão. Só aparece no celular. */
const Resumo = ({ abertas, agora }: { abertas: Solicitacao[]; agora: number }) => (
  <nav className="pular" aria-label="Solicitações na fila">
    {abertas.map((s) => {
      const tempo = tempoQueResta(s, agora);
      return (
        <a key={s.id} href={`#s-${s.id}`}>
          <Relogio parte={tempo?.parte ?? 0} />
          <b>{dinheiro(s.valor).replace(",00", "")}</b>
          <span>{tempo?.curto ?? "Venceu"}</span>
        </a>
      );
    })}
  </nav>
);

const Encerradas = ({ lista, eu, dados: { agora, fuso } }: { lista: Solicitacao[]; eu: string; dados: PaginaDeSolicitacoes }) => (
  <section aria-label="Encerradas há pouco">
    <ul className="fim">
      {lista.map((s) => {
        const { cor, titulo, porQuem } = comoAcabou(s, eu, agora, fuso);
        return <li key={s.id}><b className={cor}>{titulo}</b> <span className="fraco">{dinheiro(s.valor)} do pedido {s.pedido}, de {s.nome}. {porQuem}</span></li>;
      })}
    </ul>
  </section>
);

const Paginas = ({ pagina, mais }: { pagina: number; mais: boolean }) => (
  <nav className="pe" aria-label="Páginas">
    <span>Página {pagina}</span>
    <div>
      {pagina > 1 && <Link className="bt bt-nao" href={enderecoDaPagina(pagina - 1)} prefetch={false}>Anterior</Link>}
      {mais && <Link className="bt bt-nao" href={enderecoDaPagina(pagina + 1)} prefetch={false}>Próxima</Link>}
    </div>
  </nav>
);

const Vazia = () => (
  <Recado titulo="Nenhum reembolso aguardando">
    <p>Quando uma IA pedir um reembolso que precisa de você, ele aparece aqui, com o tempo que falta para decidir.</p>
  </Recado>
);

const Aguardando = ({ dados, abertas, agora, children }: { dados: PaginaDeSolicitacoes; abertas: Solicitacao[]; agora: number; children: ReactNode }) => (
  <main className="aprovacoes">
    <div className="abre">
      <h1>{dados.aguardando} {dados.aguardando === 1 ? "reembolso" : "reembolsos"} aguardando</h1>
      <p className="fraco">{dinheiro(dados.total)} no total</p>
    </div>
    {abertas.length > 1 && <Resumo abertas={abertas} agora={agora} />}
    <ul className="fila" aria-label="Aguardando">{children}</ul>
  </main>
);

/** O que acabou de acontecer. O botão some junto com a solicitação: quem usa teclado, ou o celular, é levado até aqui. */
function Ditos({ dito, fora, tentar }: { dito?: Dito; fora?: string; tentar: string }) {
  const lugar = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if (dito) lugar.current?.focus();
  }, [dito]);
  return (
    <div ref={lugar} tabIndex={-1} className="ditos">
      {dito && <Aviso calmo={dito.certo}>{dito.frase}</Aviso>}
      {fora && fora !== dito?.frase && <Aviso tentar={tentar}>{fora}</Aviso>}
    </div>
  );
}

export function Fila({ inicial, pagina, eu }: { inicial: PaginaDeSolicitacoes; pagina: number; eu: string }) {
  const { dados, fora, dito, atualiza, resolve } = useFila(inicial, pagina);
  const agora = useAgora(dados.agora);
  const abertas = dados.solicitacoes.filter((s) => s.situacao === "aguardando");
  const encerradas = dados.solicitacoes.filter((s) => s.situacao !== "aguardando");
  const venceram = abertas.filter((s) => !tempoQueResta(s, agora)).length;

  useEffect(() => {
    if (venceram) void atualiza();
  }, [venceram, atualiza]);

  return (
    <>
      <Ditos dito={dito} fora={fora} tentar={enderecoDaPagina(pagina)} />
      {dados.aguardando === 0 ? <Vazia /> : (
        <Aguardando dados={dados} abertas={abertas} agora={agora}>
          {abertas.map((s, i) => (
            <FaixaDaSolicitacao key={s.id} solicitacao={s} agora={agora} primeira={i === 0 && pagina === 1} minha={s.pessoa === eu} aoResolver={resolve} />
          ))}
        </Aguardando>
      )}
      {encerradas.length > 0 && <Encerradas lista={encerradas} eu={eu} dados={dados} />}
      {(pagina > 1 || dados.mais) && <Paginas pagina={pagina} mais={dados.mais} />}
    </>
  );
}
