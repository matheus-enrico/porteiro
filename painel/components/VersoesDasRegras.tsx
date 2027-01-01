import { enderecoDasRegras, quando, type PaginaDeVersoes, type Versao } from "@/lib/regras";
import { MotivoEscrito, Mudancas, quantasMudancas } from "./Mudancas";
import { Paginas } from "./Paginas";

function Mudou({ versao: { origem, propostaPor, aprovadaPor, motivo, mudancas, desde }, fuso }: { versao: Versao; fuso: string }) {
  const doArquivo = origem === "arquivo";
  return (
    <details>
      <summary>
        <time dateTime={desde}>{quando(desde, fuso)}</time>
        <b>{doArquivo ? "Pelo arquivo" : `Proposta por ${propostaPor}, aprovada por ${aprovadaPor}`}</b>
        <span className="fraco">{mudancas.length ? quantasMudancas(mudancas.length) : "Sem mudanças a mostrar"}</span>
        {doArquivo ? <p>{motivo}</p> : <MotivoEscrito por={propostaPor ?? "quem propôs"}>{motivo}</MotivoEscrito>}
      </summary>
      {mudancas.length > 0 && <Mudancas mudancas={mudancas} />}
    </details>
  );
}

export const VersoesDasRegras = ({ dados: { versoes, mais, fuso }, pagina }: { dados: PaginaDeVersoes; pagina: number }) => (
  <section className="grupo versoes" aria-label="Mudanças anteriores">
    <h2>Mudanças anteriores</h2>
    {versoes.length === 0 && <p className="fraco">Nada nesta página</p>}
    <ul aria-label="Mudanças anteriores">{versoes.map((v) => <li key={v.numero}><Mudou versao={v} fuso={fuso} /></li>)}</ul>
    {(pagina > 1 || mais) && <Paginas pagina={pagina} mais={mais} endereco={enderecoDasRegras} />}
  </section>
);
