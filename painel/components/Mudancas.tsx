import type { Mudanca } from "@/lib/historico";
import { emPalavras } from "@/lib/regras";

const CORES: Record<string, string> = { "libera mais": "espera", restringe: "sim" };

/** Cada mudança, de antes para depois, com o sentido sempre escrito. */
export const Mudancas = ({ mudancas }: { mudancas: Mudanca[] }) => (
  <ul className="mudancas" aria-label="O que muda">
    {mudancas.map((m) => {
      const { nome, antes, depois } = emPalavras(m);
      return (
        <li key={`${m.campo} ${m.de} ${m.para}`}>
          <p className="campo-mudado">{nome}</p>
          <p className="de-para">{antes && <><span className="so-leitor">Antes: </span><s>{antes}</s> </>}<span className="so-leitor">Depois: </span><b>{depois}</b></p>
          <p className={`sentido ${CORES[m.sentido] ?? ""}`}>{m.sentido}</p>
        </li>
      );
    })}
  </ul>
);

/** O motivo é o que a pessoa escreveu: sempre texto puro, separado do que a central calculou. */
export const MotivoEscrito = ({ por, children }: { por: string; children: string }) => <div className="fala"><span>Escrito por {por}</span><p>{children}</p></div>;

export const quantasMudancas = (quantas: number) => {
  if (quantas === 0) return "Nenhuma mudança ainda";
  return quantas === 1 ? "1 mudança" : `${quantas} mudanças`;
};
