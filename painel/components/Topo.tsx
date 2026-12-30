import { nomeDaEquipe } from "@/lib/historico";

export function Topo({ quem }: { quem?: { nome: string; equipe: string | null } }) {
  return (
    <header className="topo">
      <span className="marca">
        <svg viewBox="0 0 20 20" aria-hidden="true">
          <path d="M3 17.5h14M5.5 17.5V3h9v14.5M11.5 10v1" />
        </svg>
        Porteiro
      </span>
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
