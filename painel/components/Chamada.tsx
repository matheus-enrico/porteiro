import { decisao, dinheiro, hora, nomeDaEquipe, nomeDaIa, porque, type LinhaDoHistorico } from "@/lib/historico";
import { MotivoEscrito, Mudancas } from "./Mudancas";

type Props = { etapas: LinhaDoHistorico[]; fuso: string };

function autoria({ nome, equipe, ia }: LinhaDoHistorico) {
  if (!nome) return "";
  const meio = ia === "painel" ? ", no painel" : ia ? `, pelo ${nomeDaIa(ia)}` : "";
  return ` Por ${nome}${equipe ? ` (${nomeDaEquipe(equipe)})` : ""}${meio}.`;
}

/** O que aconteceu com a chamada, etapa por etapa. Diz quem foi só na primeira vez de cada pessoa. */
export function Caminho({ etapas, fuso }: Props) {
  const primeira = etapas[0];
  const versoes = [...new Set(etapas.map((e) => e.versaoRegras))];
  const ultima = etapas[etapas.length - 1];
  const { motivo: daIa, motivo_da_proposta: daProposta } = primeira.parametros;
  // Todas as etapas de uma proposta trazem a mesma lista.
  const { mudancas } = primeira;
  return (
    <>
      <ol className="caminho">
        {etapas.map((e, i) => (
          <li key={e.id}>
            <time dateTime={e.quando}>{hora(e.quando, fuso).segundo}</time>
            <div>
              <b className={decisao(e.evento).cor}>{decisao(e.evento).nome}</b>
              <p>{porque(e)}.{etapas.findIndex((outra) => outra.pessoa === e.pessoa) === i && autoria(e)}</p>
            </div>
          </li>
        ))}
      </ol>
      {daIa && <div className="fala"><span>Texto enviado pela IA, não conferido</span><p>{daIa}</p></div>}
      {mudancas.length > 0 && <Mudancas mudancas={mudancas} />}
      {daProposta && <MotivoEscrito por="quem propôs">{daProposta}</MotivoEscrito>}
      <dl className="ficha">
        {primeira.solicitacao && <div><dt>Solicitação</dt><dd>{primeira.solicitacao}</dd></div>}
        <div><dt>Chamada</dt><dd>{primeira.chamada}</dd></div>
        <div><dt>Regras na decisão</dt><dd>versão {versoes.join(", depois ")}</dd></div>
        <div><dt>Quantidade</dt><dd>{ultima.quantidade}</dd></div>
      </dl>
    </>
  );
}

function titulos({ ferramenta, parametros, evento }: LinhaDoHistorico) {
  const pedido = parametros.pedido;
  if (ferramenta === "reembolsar_pedido") {
    return [parametros.valor ? dinheiro(parametros.valor) : "Reembolso", pedido ? `Reembolso do pedido ${pedido}, em ` : "Reembolso sem pedido, em "];
  }
  if (ferramenta === "ver_solicitacao") return ["Solicitação", "Situação vista em "];
  if (ferramenta === "consultar_pedido") return [pedido ? `Pedido ${pedido}` : "Consulta", "Consulta, em "];
  return [decisao(evento).nome, "Em "];
}

export function Chamada({ etapas, fuso }: Props) {
  const [titulo, frase] = titulos(etapas[0]);
  const { dia, ano } = hora(etapas[0].quando, fuso);
  return (
    <>
      <h2>{titulo}</h2>
      <p>{frase}{dia}/{ano}</p>
      <Caminho etapas={etapas} fuso={fuso} />
    </>
  );
}
