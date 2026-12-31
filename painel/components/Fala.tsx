import { oQueFoiFeito, type Acao, type Mensagem } from "@/lib/assistente";

/** O que o Porteiro respondeu. É o que mais aparece, porque é o que vale. */
function Feito({ acao, todas }: { acao: Acao; todas: Acao[] }) {
  const { titulo, valor, detalhe, situacao } = oQueFoiFeito(acao, todas);
  return (
    <section className="feito escuro" aria-label={titulo}>
      <div>
        <h2>{titulo}</h2>
        {valor && <p className="valor">{valor}</p>}
      </div>
      <p className={`situacao ${situacao.cor}`}>{situacao.nome}</p>
      <p className="fraco">{detalhe}</p>
      <small>Informado pelo Porteiro</small>
    </section>
  );
}

/** A mensagem da pessoa e tudo o que veio dela. O texto da IA é sempre texto puro. */
export function Fala({ mensagem: { texto, aviso, feito, resposta, respondendo }, todas }: { mensagem: Mensagem; todas: Acao[] }) {
  return (
    <li>
      <p className="minha"><span className="so-leitor">Você escreveu: </span>{texto}</p>
      {aviso && <p className="parou">{aviso.texto}</p>}
      {feito.map((a, i) => <Feito key={i} acao={a} todas={todas} />)}
      {resposta && <div className="fala"><span>Escrito pela IA</span><p>{resposta}</p></div>}
      {respondendo && <p className="fraco">O assistente está respondendo</p>}
      {!respondendo && feito.length === 0 && <p className="fraco nenhuma">Nada foi feito no Porteiro com esta mensagem.</p>}
    </li>
  );
}
