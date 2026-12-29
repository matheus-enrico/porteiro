"use client";

import { useRouter } from "next/navigation";
import { useState, type FormEvent } from "react";
import { desdeQuando, enderecoDosBloqueios, nomeDoAlvo, oQueE, type Bloqueio, type PaginaDeBloqueios } from "@/lib/bloqueios";
import { pergunta } from "@/lib/navegador";
import { Ditos, type Dito } from "./Ditos";
import { FormularioDeBloqueio } from "./FormularioDeBloqueio";
import { Paginas } from "./Paginas";

/** Manda para o painel e diz se deu certo. O motivo é conferido antes, por quem chama. */
export type Envia = (endereco: string, corpo: object) => Promise<boolean>;

function Solta({ bloqueio: { id }, envia }: { bloqueio: Bloqueio; envia: Envia }) {
  const [motivo, setMotivo] = useState("");
  const [falta, setFalta] = useState(false);
  const [enviando, setEnviando] = useState(false);

  async function confirma(evento: FormEvent) {
    evento.preventDefault();
    setFalta(!motivo.trim());
    if (!motivo.trim()) return document.getElementById(`solta-${id}`)?.focus();
    setEnviando(true);
    await envia(`/bloqueios/${id}/desbloquear`, { motivo });
    setEnviando(false);
  }

  return (
    <form className="solta" onSubmit={confirma} noValidate>
      <div className="campo">
        <label htmlFor={`solta-${id}`}>Motivo do desbloqueio (obrigatório)</label>
        <input
          className="entrada" id={`solta-${id}`} type="text" maxLength={300} autoComplete="off" value={motivo} onChange={(e) => setMotivo(e.target.value)}
          aria-invalid={falta} aria-describedby={falta ? `falta-${id}` : undefined}
        />
        {falta && <small className="falta" id={`falta-${id}`}>Escreva o motivo</small>}
      </div>
      <button type="submit" className="bt bt-nao" disabled={enviando}>{enviando ? "Desbloqueando" : "Confirmar desbloqueio"}</button>
    </form>
  );
}

function Ativos({ dados: { bloqueios, quantos, mais, agora, fuso }, pagina, envia }: { dados: PaginaDeBloqueios; pagina: number; envia: Envia }) {
  return (
    <aside className="ativos" aria-label="Bloqueios ativos">
      <div className="conta">
        <b>{quantos}</b>
        <div>
          <h2>{["Ninguém está bloqueado", "bloqueio ativo"][quantos] ?? "bloqueios ativos"}</h2>
          {quantos > 0 && <p>Desbloquear também exige motivo e não traz de volta o que foi cancelado.</p>}
        </div>
      </div>
      {bloqueios.length > 0 && (
        <ul>
          {bloqueios.map((b) => (
            <li key={b.id}>
              <h3>{nomeDoAlvo(b.tipo, b.nome)}</h3><span className="nao">Bloqueado</span>
              <p className="fraco">{oQueE(b)}</p>
              <p className="porque">{b.motivo}</p>
              <p className="fraco">Por {b.quemBloqueou}, {desdeQuando(b.quando, agora, fuso)}</p>
              <details>
                <summary className="bt bt-nao" aria-label={`Desbloquear ${nomeDoAlvo(b.tipo, b.nome)}`}>Desbloquear</summary>
                <Solta bloqueio={b} envia={envia} />
              </details>
            </li>
          ))}
        </ul>
      )}
      {(pagina > 1 || mais) && <Paginas pagina={pagina} mais={mais} endereco={enderecoDosBloqueios} />}
    </aside>
  );
}

export function Bloqueios({ dados, pagina }: { dados: PaginaDeBloqueios; pagina: number }) {
  const router = useRouter();
  const [dito, setDito] = useState<Dito>();

  const envia: Envia = async (endereco, corpo) => {
    setDito(undefined);
    const { certo, saida, frase } = await pergunta(endereco, { method: "POST", body: JSON.stringify(corpo) });
    if (saida) {
      router.replace(saida);
      return false;
    }
    setDito({ certo, frase });
    // Também na recusa: ela pode ser porque outra pessoa bloqueou ou desbloqueou antes.
    router.refresh();
    return certo;
  };

  return (
    <>
      <Ditos dito={dito} />
      <main className="duas">
        <FormularioDeBloqueio envia={envia} />
        <Ativos dados={dados} pagina={pagina} envia={envia} />
      </main>
    </>
  );
}
