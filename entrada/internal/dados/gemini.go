package dados

import (
	"bytes"
	"context"
	"encoding/json"
	"fmt"
	"io"
	"log/slog"
	"net/http"
	"regexp"
	"slices"

	"app/internal/negocio"
)

// EnderecoDoGemini é fixo no código: a chave só sai para ele.
const EnderecoDoGemini = "https://generativelanguage.googleapis.com"

const (
	caminhoDoGemini = "/v1beta/interactions"
	versaoDoGemini  = "2026-05-20"
)

// Gemini pergunta ao modelo do Google, pela API Interactions.
type Gemini struct {
	endereco, chave, modelo string
	rede                    *http.Client
}

// NovoGemini recebe o endereço para os testes poderem trocá-lo. Na aplicação, é sempre EnderecoDoGemini.
func NovoGemini(endereco, chave, modelo string) Gemini {
	return Gemini{endereco: endereco, chave: chave, modelo: modelo, rede: &http.Client{
		// Só esta ligação sai para a internet, e por isso só ela respeita o HTTPS_PROXY do computador.
		Transport: &http.Transport{Proxy: http.ProxyFromEnvironment, ForceAttemptHTTP2: true},
		// Seguir um redirecionamento levaria a chave para outro lugar.
		CheckRedirect: func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse },
	}}
}

// Nome é o do modelo configurado.
func (g Gemini) Nome() string { return g.modelo }

type configuracao struct {
	RespostaMaxima int    `json:"max_output_tokens"`
	Raciocinio     string `json:"thinking_level"`
}

type perguntaAoGemini struct {
	Modelo      string               `json:"model"`
	Guarda      bool                 `json:"store"`
	Instrucoes  string               `json:"system_instruction,omitempty"`
	Conversa    []negocio.Passo      `json:"input"`
	Ferramentas []negocio.Ferramenta `json:"tools,omitempty"`
	Config      configuracao         `json:"generation_config"`
}

// Pergunta faz uma chamada só: repetir gastaria de novo.
func (g Gemini) Pergunta(ctx context.Context, p negocio.Pergunta) (negocio.Resposta, error) {
	corpo, err := json.Marshal(perguntaAoGemini{Modelo: g.modelo, Instrucoes: p.Instrucoes, Conversa: p.Conversa, Ferramentas: p.Ferramentas,
		Config: configuracao{negocio.RespostaMaxima, "minimal"}})
	if err != nil {
		return negocio.Resposta{}, fmt.Errorf("%w: %w", negocio.ErrPerguntaRecusada, err)
	}
	pedido, err := http.NewRequestWithContext(ctx, http.MethodPost, g.endereco+caminhoDoGemini, bytes.NewReader(corpo))
	if err != nil {
		return negocio.Resposta{}, fmt.Errorf("%w: %w", negocio.ErrPerguntaRecusada, err)
	}
	pedido.Header.Set("Content-Type", "application/json")
	pedido.Header.Set("Api-Revision", versaoDoGemini)
	pedido.Header.Set("X-Goog-Api-Key", g.chave)
	resposta, err := g.rede.Do(pedido)
	if err != nil {
		return negocio.Resposta{}, fmt.Errorf("%w: %w", negocio.ErrModeloSemResposta, err)
	}
	defer func() { _ = resposta.Body.Close() }()
	lido, err := io.ReadAll(io.LimitReader(resposta.Body, respostaMaxima))
	if err != nil {
		return negocio.Resposta{}, fmt.Errorf("%w: %w", negocio.ErrModeloSemResposta, err)
	}
	if err := recusa(resposta.StatusCode, lido); err != nil {
		return negocio.Resposta{}, err
	}
	return leResposta(lido)
}

var nomeDeErro = regexp.MustCompile(`^[A-Za-z_]{1,60}$`)

// recusa diz se ele gastou: um 4xx, ou o 503 de modelo sobrecarregado, é recusado antes de o modelo trabalhar. No resto, ninguém sabe.
func recusa(codigo int, corpo []byte) error {
	if codigo == http.StatusOK {
		return nil
	}
	// Do erro, só o nome vai para o log: a mensagem poderia repetir a conversa.
	var lido struct {
		Erro struct {
			Nome string `json:"status"`
		} `json:"error"`
	}
	_ = json.Unmarshal(corpo, &lido)
	if !nomeDeErro.MatchString(lido.Erro.Nome) {
		lido.Erro.Nome = "sem nome"
	}
	slog.Warn("o Gemini recusou", "codigo", codigo, "erro", lido.Erro.Nome)
	switch {
	case codigo == http.StatusTooManyRequests, codigo == http.StatusServiceUnavailable && lido.Erro.Nome == "UNAVAILABLE":
		return negocio.ErrModeloOcupado
	case codigo >= 400 && codigo < 500 && codigo != http.StatusRequestTimeout:
		return negocio.ErrPerguntaRecusada
	default:
		return negocio.ErrModeloSemResposta
	}
}

type respostaDoGemini struct {
	Situacao string          `json:"status"`
	Passos   []negocio.Passo `json:"steps"`
	Uso      struct {
		Entrada     int  `json:"total_input_tokens"`
		Saida       int  `json:"total_output_tokens"`
		Raciocinio  int  `json:"total_thought_tokens"`
		Ferramentas int  `json:"total_tool_use_tokens"`
		Total       *int `json:"total_tokens"`
	} `json:"usage"`
}

// leResposta exige o total: sem ele, ninguém sabe quanto foi gasto, e a reserva fica.
func leResposta(corpo []byte) (negocio.Resposta, error) {
	var lida respostaDoGemini
	if err := json.Unmarshal(corpo, &lida); err != nil {
		return negocio.Resposta{}, fmt.Errorf("%w: a resposta não está no formato esperado", negocio.ErrModeloSemResposta)
	}
	u := lida.Uso
	if u.Total == nil || min(*u.Total, u.Entrada, u.Saida, u.Raciocinio, u.Ferramentas) < 0 {
		return negocio.Resposta{}, fmt.Errorf("%w: a resposta não diz quanto gastou", negocio.ErrModeloSemResposta)
	}
	if !slices.Contains([]string{"completed", "requires_action", "incomplete"}, lida.Situacao) {
		lida.Situacao, lida.Passos = "incomplete", nil // gastou, mas não terminou
	}
	return negocio.Resposta{Situacao: lida.Situacao, Passos: lida.Passos,
		Uso: negocio.Uso{Entrada: u.Entrada + u.Ferramentas, Saida: u.Saida + u.Raciocinio, Total: *u.Total}}, nil
}
