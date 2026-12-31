import { useRouter } from "next/navigation";
import { useCallback, useEffect, useRef, useState } from "react";
import type { Atualizada, Conversa, GastoDeHoje, Mensagem, Respondida } from "@/lib/assistente";
import { pergunta } from "@/lib/navegador";

const OLHA_A_CADA = 2000;

/** Troca a mensagem de mesmo id, ou põe no fim. */
const junta = (mensagens: Mensagem[], nova: Mensagem) =>
  mensagens.some((m) => m.id === nova.id) ? mensagens.map((m) => (m.id === nova.id ? nova : m)) : [...mensagens, nova];

export function useConversa(inicial: Conversa, hojeAoAbrir: GastoDeHoje, recusa?: string) {
  const router = useRouter();
  const [mensagens, setMensagens] = useState(inicial.mensagens);
  const [demonstracao, setDemonstracao] = useState(inicial.demonstracao);
  const [hoje, setHoje] = useState(hojeAoAbrir);
  const [recado, setRecado] = useState(recusa);
  const [enviando, setEnviando] = useState(false);
  /** Vale na hora, e não no próximo desenho da tela: dois cliques seguidos mandam uma vez só. */
  const ocupado = useRef(false);
  const vez = useRef(0);
  /** A que não teve resposta. Mandada de novo igual, leva o mesmo id: o assistente não a processa duas vezes. */
  const perdida = useRef<{ id: string; texto: string }>(undefined);

  const aprende = useCallback((dito: { demonstracao: boolean | null; hoje: GastoDeHoje | null }) => {
    // Uma conversa nova ainda não diz com que modelo fala: vale o que já se sabia.
    setDemonstracao((antes) => dito.demonstracao ?? antes);
    setHoje((antes) => dito.hoje ?? antes);
  }, []);

  /** A conversa como está no assistente. Nada quando ele não respondeu, ou quando a resposta chegou atrasada. */
  const atualiza = useCallback(async () => {
    const minha = ++vez.current;
    const { certo, saida, lido } = await pergunta("/assistente/conversa");
    if (minha !== vez.current) return undefined;
    if (saida) router.replace(saida);
    if (!certo) return undefined;
    const nova = lido as Atualizada;
    setMensagens(nova.mensagens);
    aprende(nova);
    return nova.mensagens;
  }, [router, aprende]);

  const respondendo = enviando || mensagens.some((m) => m.respondendo);

  useEffect(() => {
    const olha = () => {
      if (document.visibilityState === "visible" && !ocupado.current) void atualiza();
    };
    document.addEventListener("visibilitychange", olha);
    // Recarregada no meio, ou com outra aba falando: a resposta não vem por aqui, e é preciso ir vê-la.
    const id = respondendo ? setInterval(olha, OLHA_A_CADA) : undefined;
    return () => {
      document.removeEventListener("visibilitychange", olha);
      clearInterval(id);
    };
  }, [respondendo, atualiza]);

  async function comecando(faz: () => Promise<boolean>) {
    if (ocupado.current) return true;
    ocupado.current = true;
    vez.current += 1;
    setEnviando(true);
    setRecado(undefined);
    const certo = await faz();
    ocupado.current = false;
    setEnviando(false);
    return certo;
  }

  /** Falso quando a mensagem não entrou na conversa: o texto volta para quem escreveu. */
  const envia = (texto: string) => comecando(async () => {
    const nova = perdida.current?.texto === texto ? perdida.current : { id: crypto.randomUUID(), texto };
    perdida.current = nova;
    const antes = mensagens;
    setMensagens(junta(antes, { ...nova, resposta: null, feito: [], aviso: null, respondendo: true }));
    const { certo, saida, frase, lido } = await pergunta("/assistente/mensagens", { method: "POST", body: JSON.stringify(nova) });
    if (saida) {
      router.replace(saida);
      return true;
    }
    if (certo) {
      const dito = lido as Respondida;
      perdida.current = undefined;
      setMensagens((m) => junta(m, dito.respondida));
      aprende(dito);
      return true;
    }
    const guardadas = await atualiza();
    if (guardadas?.some((m) => m.id === nova.id)) {
      perdida.current = undefined;
      return true;
    }
    if (!guardadas) setMensagens(antes);
    setRecado(frase);
    return false;
  });

  const limpa = () => comecando(async () => {
    const { certo, saida, frase } = await pergunta("/assistente/limpar", { method: "POST" });
    if (saida) router.replace(saida);
    else if (certo) setMensagens([]);
    else {
      setRecado(frase);
      await atualiza();
    }
    return certo;
  });

  return { mensagens, demonstracao, hoje, recado, respondendo, envia, limpa };
}
