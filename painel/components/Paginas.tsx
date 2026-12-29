import Link from "next/link";

export const Paginas = ({ pagina, mais, endereco }: { pagina: number; mais: boolean; endereco: (pagina: number) => string }) => (
  <nav className="pe" aria-label="Páginas">
    <span>Página {pagina}</span>
    <div>
      {pagina > 1 && <Link className="bt bt-nao" href={endereco(pagina - 1)} prefetch={false}>Anterior</Link>}
      {mais && <Link className="bt bt-nao" href={endereco(pagina + 1)} prefetch={false}>Próxima</Link>}
    </div>
  </nav>
);
