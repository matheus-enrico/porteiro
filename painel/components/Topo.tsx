import { nomeDaEquipe } from "@/lib/historico";
import { telasDe, type Tela } from "@/lib/telas";

type Quem = { nome: string; equipe: string | null; telas: string[] };

/** Só para quem tem mais de uma. Não são Links: abrir o assistente pode passar pelo Keycloak, e o Next não segue até lá. */
function Telas({ quais, atual }: { quais: string[]; atual?: Tela }) {
  const telas = telasDe(quais);
  if (telas.length < 2) return null;
  return (
    <nav className="telas" aria-label="Telas">
      {telas.map((t) => <a key={t.tela} href={t.endereco} aria-current={t.tela === atual ? "page" : undefined}>{t.nome}</a>)}
    </nav>
  );
}

export function Topo({ quem, atual }: { quem?: Quem; atual?: Tela }) {
  return (
    <header className="topo">
      <span className="marca">
        <svg viewBox="0 0 20 20" aria-hidden="true">
          <path d="M3 17.5h14M5.5 17.5V3h9v14.5M11.5 10v1" />
        </svg>
        Porteiro
      </span>
      {quem && <Telas quais={quem.telas} atual={atual} />}
      {quem && (
        <div className="quem">
          <span>{quem.equipe ? `${quem.nome}, ${nomeDaEquipe(quem.equipe)}` : quem.nome}</span>
          <form action="/sair" method="post">
            <button type="submit" className="bt bt-nao sair">Sair</button>
          </form>
        </div>
      )}
    </header>
  );
}
