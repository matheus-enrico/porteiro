import { decisao, dinheiro, hora, nomeDaEquipe, nomeDaIa, porque, type LinhaDoHistorico } from "@/lib/historico";

type Props = { etapas: LinhaDoHistorico[]; fuso: string };

function autoria({ nome, equipe, ia }: LinhaDoHistorico) {
  if (!nome) return "";
  const meio = ia === "painel" ? ", no painel" : ia ? `, pelo ${nomeDaIa(ia)}` : "";
  return ` Por ${nome}${equipe ? ` (${nomeDaEquipe(equipe)})` : ""}${meio}.`;
}

/** O que aconteceu com a chamada, etapa por etapa. Diz de novo quem foi só quando muda a pessoa. */
export function Caminho({ etapas, fuso }: Props) {
  const primeira = etapas[0];
  const ultima = etapas[etapas.length - 1];
  const daIa = primeira.parametros.motivo;
  return (
    <>
      <ol className="caminho">
        {etapas.map((e, i) => (
          <li key={e.id}>
            <time dateTime={e.quando}>{hora(e.quando, fuso).segundo}</time>
            <div>
              <b className={decisao(e.evento).cor}>{decisao(e.evento).nome}</b>
              <p>{porque(e)}.{e.pessoa !== etapas[i - 1]?.pessoa && autoria(e)}</p>
            </div>
          </li>
        ))}
      </ol>
      {daIa && <div className="fala"><span>Texto enviado pela IA, não conferido</span><p>{daIa}</p></div>}
      <dl className="ficha">
        {primeira.solicitacao && <div><dt>Solicitação</dt><dd>{primeira.solicitacao}</dd></div>}
        <div><dt>Chamada</dt><dd>{primeira.chamada}</dd></div>
        <div><dt>Regras na decisão</dt><dd>versão {ultima.versaoRegras}</dd></div>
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
