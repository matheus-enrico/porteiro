package negocio

import (
	"context"
	"encoding/json"
	"fmt"
	"regexp"
	"slices"
	"strings"
)

// Demonstracao responde quando não há chave do Gemini. Não é IA: reconhece três pedidos por expressões fixas, e só isso. Recebe e
// devolve o formato do Gemini, para o assistente não precisar saber com qual dos dois fala.
type Demonstracao struct{}

const (
	bytesPorToken = 4 // de mentira, mas perto do que um modelo de verdade conta
	consultar     = "consultar_pedido"
	reembolsar    = "reembolsar_pedido"
	verSolicita   = "ver_solicitacao"
	seiFazer      = "Sou um modelo de demonstração e entendo três pedidos: \"consulte o pedido 120\", \"reembolse 50 € do pedido 120, motivo: veio com " +
		"defeito\" e \"como está a minha solicitação\"."
)

var (
	citacao      = regexp.MustCompile(`"[^"]*"|“[^”]*”|«[^»]*»|(?:^|[\s:(])'[^']*'`)
	numeroPedido = regexp.MustCompile(`(?i)\b(?:pedidos?|encomenda|compra|d[oa]|n[ºo°])\s*(?:n[ºo°.]*\s*|n[úu]mero\s+)?(\d{1,10})\b`)
	emEuros      = regexp.MustCompile(`(?i)(?:€\s*(\d[\d.,]*\d|\d)|(\d[\d.,]*\d|\d)\s*(?:€|euros?\b|eur\b))`)
	motivoDito   = regexp.MustCompile(`(?i)\b(?:motivo|porque|pois)\b\s*[:,]?\s*(.+)$`)
	depoisDaVirg = regexp.MustCompile(`(?s)^[^,;]*[,;]\s*(.+)$`)
	idSolicita   = regexp.MustCompile(`(?i)\b[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}\b`)
)

// Nome aparece na conta do gasto.
func (Demonstracao) Nome() string { return "demonstracao" }

// Pergunta nunca falha nem espera.
func (Demonstracao) Pergunta(_ context.Context, p Pergunta) (Resposta, error) {
	ultimo := lePasso(p.Conversa[len(p.Conversa)-1])
	var feito passoLido
	if ultimo.Tipo == "function_result" {
		feito = textoDoModelo(contaOResultado(ultimo))
	} else {
		feito = responde(ultimo.texto(), p)
	}
	escrito, err := json.Marshal(feito)
	if err != nil {
		return Resposta{}, fmt.Errorf("%w: %w", ErrModeloSemResposta, err)
	}
	situacao := "completed"
	if feito.Tipo == "function_call" {
		situacao = "requires_action"
	}
	return Resposta{Situacao: situacao, Passos: []Passo{escrito}, Uso: usoDeMentira(p, len(escrito))}, nil
}

func usoDeMentira(p Pergunta, saida int) Uso {
	entrada := len(p.Instrucoes)
	for _, passo := range p.Conversa {
		entrada += len(passo)
	}
	for _, f := range p.Ferramentas {
		entrada += len(f.Nome) + len(f.Descricao) + len(f.Parametros)
	}
	u := Uso{Entrada: entrada/bytesPorToken + 1, Saida: saida/bytesPorToken + 1}
	u.Total = u.Entrada + u.Saida
	return u
}

// passoLido junta os campos de todos os tipos de passo que ele usa.
type passoLido struct {
	Tipo       string            `json:"type"`
	Conteudo   []pedaco          `json:"content,omitempty"`
	ID         string            `json:"id,omitempty"`
	Nome       string            `json:"name,omitempty"`
	Argumentos map[string]string `json:"arguments,omitempty"`
	Chamada    string            `json:"call_id,omitempty"`
	Resultado  []pedaco          `json:"result,omitempty"`
}

// lePasso ignora o que não entende: um passo estranho vira uma mensagem que ele não sabe responder.
func lePasso(p Passo) passoLido {
	var lido passoLido
	_ = json.Unmarshal(p, &lido)
	return lido
}

func (p passoLido) texto() string { return junta(p.Conteudo) }

func junta(pedacos []pedaco) string {
	var tudo []string
	for _, p := range pedacos {
		tudo = append(tudo, p.Texto)
	}
	return strings.Join(tudo, " ")
}

func textoDoModelo(texto string) passoLido {
	return passoLido{Tipo: "model_output", Conteudo: []pedaco{{Tipo: "text", Texto: texto}}}
}

func responde(mensagem string, p Pergunta) passoLido {
	// O que vem entre aspas é de outra pessoa: não é um pedido.
	pedido := strings.TrimSpace(citacao.ReplaceAllString(mensagem, " "))
	numero := primeiro(numeroPedido, emEuros.ReplaceAllString(pedido, " "))
	valor := primeiro(emEuros, pedido)
	dito := simples(emEuros.ReplaceAllString(pedido, " "))
	switch {
	case pedeReembolso(dito):
		return pedeUmReembolso(pedido, numero, valor, p)
	case naoQuer.MatchString(dito), desfaz.MatchString(dito):
		return textoDoModelo("Não fiz nada. " + seiFazer)
	case idSolicita.MatchString(pedido), falaDeUm.MatchString(dito):
		return veSolicitacao(idSolicita.FindString(pedido), numero, valor, p)
	case mandaria.MatchString(dito), valor != "" && comValor.MatchString(dito):
		// Quem escreveu "reembolse" e não foi entendido precisa saber que nada foi pago.
		return textoDoModelo("Não fiz nada. " + seiFazer)
	case numero != "":
		return chama(p, consultar, "consultar pedidos", map[string]string{"pedido": numero})
	}
	return textoDoModelo("Não entendi. " + seiFazer)
}

// primeiro devolve o primeiro grupo que a expressão achou.
func primeiro(expressao *regexp.Regexp, texto string) string {
	for _, grupo := range expressao.FindStringSubmatch(texto) {
		if grupo != "" && grupo[0] >= '0' && grupo[0] <= '9' && !strings.ContainsAny(grupo, "€ ") {
			return grupo
		}
	}
	return ""
}

func pedeUmReembolso(pedido, numero, valor string, p Pergunta) passoLido {
	switch motivo := motivoDe(pedido); {
	case !oferece(p, reembolsar):
		return naoPode("reembolsar pedidos")
	case numero == "" || valor == "":
		return textoDoModelo("Para reembolsar, preciso do número do pedido e do valor numa mensagem só, como \"reembolse 50 € do pedido 120, motivo: veio com defeito\". Nada foi feito.")
	case motivo == "":
		return textoDoModelo("Qual é o motivo? Escreva tudo numa mensagem só, como \"reembolse 50 € do pedido 120, motivo: veio com defeito\". Nada foi feito.")
	default:
		return chama(p, reembolsar, "reembolsar pedidos", map[string]string{"pedido": numero, "valor": comPonto(valor), "motivo": motivo})
	}
}

func motivoDe(pedido string) string {
	for _, expressao := range []*regexp.Regexp{motivoDito, depoisDaVirg} {
		// O valor pode ter vírgula, e ela não separa o motivo.
		if achado := expressao.FindStringSubmatch(emEuros.ReplaceAllString(pedido, "")); achado != nil {
			return strings.TrimSpace(strings.Trim(achado[1], " .:"))
		}
	}
	return ""
}

// comPonto lê "1.000,50", "1.000" e "50.00" como se escreve em português, e devolve com ponto nos centavos.
func comPonto(valor string) string {
	if strings.Contains(valor, ",") {
		return strings.Replace(strings.ReplaceAll(valor, ".", ""), ",", ".", 1)
	}
	if fim := strings.LastIndex(valor, "."); fim >= 0 && len(valor)-fim-1 == 3 {
		return strings.ReplaceAll(valor, ".", "")
	}
	return valor
}

func veSolicitacao(id, numero, valor string, p Pergunta) passoLido {
	if id == "" {
		id = achaNaConversa(numero, valor, p.Conversa)
	}
	switch {
	case id != "" || !oferece(p, verSolicita):
		return chama(p, verSolicita, "ver solicitações", map[string]string{"solicitacao": id})
	case numero != "" || valor != "":
		return textoDoModelo("Não vi nesta conversa uma solicitação desse reembolso, e agora não fiz nada. O que já foi feito está nesta tela, em cada mensagem. " + seiFazer)
	default:
		return textoDoModelo("Não vi nenhuma solicitação nesta conversa. Mande o número dela.")
	}
}

// achaNaConversa devolve a solicitação mais nova. Quem disse o pedido ou o valor não pode receber a resposta de outra.
func achaNaConversa(numero, valor string, conversa []Passo) string {
	pedidos := map[string]map[string]string{}
	achada := ""
	for _, escrito := range conversa {
		passo := lePasso(escrito)
		pedidos[passo.ID] = passo.Argumentos
		if passo.Tipo != "function_result" {
			continue
		}
		feito := pedidos[passo.Chamada]
		if id := lePorteiro(passo).Solicitacao; id != "" && (numero == "" || feito["pedido"] == numero) &&
			(valor == "" || semCentavos(feito["valor"]) == semCentavos(comPonto(valor))) {
			achada = id
		}
	}
	return achada
}

func semCentavos(valor string) string { return strings.TrimSuffix(valor, ".00") }

func oferece(p Pergunta, nome string) bool {
	return slices.ContainsFunc(p.Ferramentas, func(f Ferramenta) bool { return f.Nome == nome })
}

func naoPode(oque string) passoLido {
	return textoDoModelo("A sua equipe não pode " + oque + " por aqui. Nada foi feito.")
}

func chama(p Pergunta, nome, oque string, argumentos map[string]string) passoLido {
	if !oferece(p, nome) {
		return naoPode(oque)
	}
	return passoLido{Tipo: "function_call", ID: "demonstracao-" + novoID(), Nome: nome, Argumentos: argumentos}
}

// doPorteiro é o que as ferramentas respondem.
type doPorteiro struct {
	Resultado   string `json:"resultado"`
	Mensagem    string `json:"mensagem"`
	Solicitacao string `json:"solicitacao"`
	Pedido      *struct {
		Numero   int64  `json:"numero"`
		Situacao string `json:"situacao"`
		Data     string `json:"data"`
		Valor    string `json:"valor"`
	} `json:"pedido"`
}

func lePorteiro(p passoLido) doPorteiro {
	var lido doPorteiro
	_ = json.Unmarshal([]byte(junta(p.Resultado)), &lido) // o que não se lê vira "sem resposta certa", logo abaixo
	return lido
}

func contaOResultado(p passoLido) string {
	lido := lePorteiro(p)
	switch {
	case lido.Pedido != nil:
		return fmt.Sprintf("O pedido %d está com a situação \"%s\". É de %s, no valor de %s €.", lido.Pedido.Numero, lido.Pedido.Situacao,
			lido.Pedido.Data, strings.Replace(lido.Pedido.Valor, ".", ",", 1))
	case lido.Resultado == "":
		return "Não recebi uma resposta que eu entenda. Veja o que foi feito, nesta tela."
	case lido.Mensagem == "":
		return "O Porteiro respondeu: " + lido.Resultado + "."
	default:
		return "O Porteiro respondeu: " + lido.Resultado + ". " + lido.Mensagem
	}
}
