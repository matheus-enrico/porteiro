import type { ReactNode } from "react";
import { nomeDaEquipe } from "@/lib/historico";
import { frasesDaEquipe, LIMITES, lista, TELAS_QUE_MUDAM, valorDoLimite, type ConteudoDasRegras } from "@/lib/regras";

export const Grupo = ({ nome, children }: { nome: string; children: ReactNode }) => <section className="grupo" aria-label={nome}><h2>{nome}</h2>{children}</section>;

const SO_PELO_ARQUIVO = "Só muda pelo arquivo";
const escritas = (equipes: string[]) => lista(equipes.map(nomeDaEquipe));

export const Fuso = ({ fuso }: { fuso: string }) => <p className="fraco">O dia começa à meia-noite de {fuso}. {SO_PELO_ARQUIVO}.</p>;

/** O que ninguém muda por aqui: quem abre esta tela e quem aprova. */
export const Trancadas = ({ regras }: { regras: ConteudoDasRegras }) => (
  <>
    <div><dt>Regras</dt><dd>{escritas(regras.telas.regras)}<small>{SO_PELO_ARQUIVO}</small></dd></div>
    <div><dt>Quem aprova as regras</dt><dd>{escritas(regras.aprovadores_das_regras)}<small>{SO_PELO_ARQUIVO}</small></dd></div>
  </>
);

export const RegrasValendo = ({ regras }: { regras: ConteudoDasRegras }) => (
  <>
    <Grupo nome="Limites">
      {LIMITES.map((l) => <p key={l.campo}>{l.frase(valorDoLimite(l, l.le(regras)))}</p>)}
      <Fuso fuso={regras.fuso} />
    </Grupo>
    <Grupo nome="Equipes">
      {Object.entries(regras.equipes).map(([nome, equipe]) => (
        <div className="equipe" key={nome}>
          <h3>{nomeDaEquipe(nome)}</h3>
          {frasesDaEquipe(equipe).map((f) => <p key={f}>{f}</p>)}
        </div>
      ))}
    </Grupo>
    <Grupo nome="Telas">
      <dl className="quem-abre">
        {TELAS_QUE_MUDAM.map((t) => <div key={t.tela}><dt>{t.nome}</dt><dd>{escritas(regras.telas[t.tela] ?? [])}</dd></div>)}
        <Trancadas regras={regras} />
      </dl>
    </Grupo>
  </>
);
