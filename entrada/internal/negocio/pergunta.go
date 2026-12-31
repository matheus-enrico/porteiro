package negocio

import (
	"bytes"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"slices"
)

const (
	assistente = "assistente"
	// PerguntaMaxima é o tamanho do que o assistente manda, com instruções e ferramentas.
	PerguntaMaxima = 16 << 10
	// RespostaMaxima é em tokens, já com o raciocínio do modelo. Quem decide é a entrada, e não o assistente.
	RespostaMaxima = 2048
	folgaDaReserva = 1000
)

var (
	// ErrModeloOcupado quer dizer: ele recusou sem gastar, e vale tentar daqui a pouco.
	ErrModeloOcupado = errors.New("o modelo está ocupado")
	// ErrPerguntaRecusada quer dizer: ele recusou sem gastar, e a mesma pergunta não vai passar.
	ErrPerguntaRecusada = errors.New("o modelo não aceitou a pergunta")
	// ErrModeloSemResposta quer dizer: ninguém sabe se ele gastou.
	ErrModeloSemResposta = errors.New("o modelo não respondeu")
	// ErrReservaSemResposta quer dizer: a central não disse se reservou. O modelo não é chamado.
	ErrReservaSemResposta = errors.New("a central não respondeu à reserva")
	// ErrReservaDesconhecida quer dizer: não há o que acertar.
	ErrReservaDesconhecida = errors.New("a central não conhece esta reserva")
)

// NaoReservou é a central recusando a reserva. Motivo é o nome que ela deu, como pessoa_bloqueada ou teto_do_dia.
type NaoReservou struct {
	Codigo          int
	Motivo, Detalhe string
	VoltaEm         string // só no teto do dia
}

func (n NaoReservou) Error() string { return "a central não reservou: " + n.Motivo }

// Passo é um pedaço da conversa, no formato da API Interactions do Gemini. O que o modelo mandou volta a ele sem mudar nada.
type Passo = json.RawMessage

// Pergunta é tudo o que o assistente pode dizer ao modelo.
type Pergunta struct {
	Instrucoes  string       `json:"instrucoes"`
	Conversa    []Passo      `json:"conversa"`
	Ferramentas []Ferramenta `json:"ferramentas"`
}

// Ferramenta é uma função que o modelo pode pedir. Quem a executa é o assistente.
type Ferramenta struct {
	Tipo       string          `json:"type"`
	Nome       string          `json:"name"`
	Descricao  string          `json:"description"`
	Parametros json.RawMessage `json:"parameters"`
}

// Uso é o que o modelo diz que gastou. O total inclui o raciocínio, e é ele que conta no teto.
type Uso struct {
	Entrada int `json:"tokens_entrada"`
	Saida   int `json:"tokens_saida"`
	Total   int `json:"total"`
}

// Resposta é o que o modelo devolveu.
type Resposta struct {
	Situacao string
	Passos   []Passo
	Uso      Uso
}

// Gasto é uma reserva: o que se separa na central antes de perguntar.
type Gasto struct {
	ID     string `json:"id"`
	Modelo string `json:"modelo"`
	Tokens int    `json:"tokens"`
}

// reservaDe é o máximo que a pergunta pode gastar: nenhum token tem menos de 1 byte.
func reservaDe(tamanho int, modelo string) Gasto {
	return Gasto{ID: novoID(), Modelo: modelo, Tokens: tamanho + folgaDaReserva + RespostaMaxima}
}

var (
	passosAceitos = []string{"user_input", "model_output", "function_call", "function_result", "thought"}
	soTexto       = []string{"user_input", "model_output"}
)

// LePergunta recusa o que não for instrução, conversa ou ferramenta: o modelo, o máximo da resposta e o "não guardar" são da entrada.
func LePergunta(corpo []byte) (Pergunta, error) {
	var p Pergunta
	leitor := json.NewDecoder(bytes.NewReader(corpo))
	leitor.DisallowUnknownFields()
	if err := leitor.Decode(&p); err != nil {
		return Pergunta{}, errors.New("só passam instrucoes, conversa e ferramentas, em JSON")
	}
	if _, err := leitor.Token(); !errors.Is(err, io.EOF) {
		return Pergunta{}, errors.New("há mais coisa depois do JSON")
	}
	if len(p.Conversa) == 0 {
		return Pergunta{}, errors.New("a conversa está vazia")
	}
	for i, passo := range p.Conversa {
		if !passoServe(passo) {
			return Pergunta{}, fmt.Errorf("o item %d da conversa não é um passo conhecido", i+1)
		}
	}
	for i, f := range p.Ferramentas {
		// Só função: as outras do Gemini, como a busca, gastam e saem para a internet.
		if f.Tipo != "function" || f.Nome == "" || !objeto(f.Parametros) {
			return Pergunta{}, fmt.Errorf("a ferramenta %d não é uma função com nome e parâmetros", i+1)
		}
	}
	return p, nil
}

// pedaco é um trecho de texto dentro de um passo.
type pedaco struct {
	Tipo  string `json:"type"`
	Texto string `json:"text"`
}

func passoServe(passo Passo) bool {
	var lido struct {
		Tipo     string          `json:"type"`
		Conteudo json.RawMessage `json:"content"`
	}
	if json.Unmarshal(passo, &lido) != nil || !slices.Contains(passosAceitos, lido.Tipo) {
		return false
	}
	if !slices.Contains(soTexto, lido.Tipo) {
		return true
	}
	var pedacos []pedaco
	if json.Unmarshal(lido.Conteudo, &pedacos) != nil {
		return false
	}
	return !slices.ContainsFunc(pedacos, func(p pedaco) bool { return p.Tipo != "text" })
}

func objeto(texto json.RawMessage) bool {
	var lido map[string]json.RawMessage
	return json.Unmarshal(texto, &lido) == nil && lido != nil
}
