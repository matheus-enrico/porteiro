// Package rotas recebe os pedidos HTTP e devolve as respostas.
package rotas

import (
	"context"
	"encoding/json"
	"log/slog"
	"net/http"
	"time"

	"app/internal/negocio"
)

// Conferente diz de quem é o crachá, ou por que ele não vale.
type Conferente interface {
	Confere(ctx context.Context, cracha string) (negocio.Quem, error)
}

// Limite é quantas chamadas por minuto cabem. Falso quando a central nunca disse.
type Limite interface{ Atual() (int, bool) }

// Frequencia conta a chamada e diz quanto falta para poder de novo.
type Frequencia interface {
	Espera(quem negocio.Quem, ferramenta bool, limite int) time.Duration
}

// Recusas guarda o que não passou, para o histórico.
type Recusas interface {
	Conta(motivo, origem string, quem negocio.Quem)
}

// Central recebe o que passou.
type Central interface {
	Repassa(ctx context.Context, cracha string, m negocio.Mensagem) (negocio.Mensagem, error)
}

// Prova diz se quem chama é o assistente.
type Prova interface {
	Confere(ctx context.Context, prova string) error
}

// Modelo responde ao assistente e fecha a conta do que gastou.
type Modelo interface {
	Modelo() string
	Pergunta(ctx context.Context, cracha string, p negocio.Pergunta, tamanho int) (negocio.Resposta, error)
}

// Porta é tudo o que as rotas usam.
type Porta struct {
	Entrada string // o endereço pelo qual as IAs a chamam
	Emissor string
	Chave   negocio.ChavePublica

	Conferente Conferente
	Limite     Limite
	Frequencia Frequencia
	Recusas    Recusas
	Central    Central

	Prova        Prova
	Modelo       Modelo
	Demonstracao bool // quem responde não é o Gemini
}

// Novas devolve todas as rotas da aplicação.
func Novas(p Porta) http.Handler {
	mux := http.NewServeMux()
	mux.HandleFunc("GET /saude", saude)
	mux.HandleFunc("GET /.well-known/oauth-protected-resource", p.ondeEntrar)
	mux.HandleFunc("GET /interno/chaves", p.chaves)
	mux.HandleFunc("POST /mcp", p.mcp)
	mux.HandleFunc("POST /modelo", p.modelo)
	return mux
}

// ondeEntrar é como a IA descobre o login (RFC 9728).
func (p Porta) ondeEntrar(w http.ResponseWriter, _ *http.Request) {
	responder(w, http.StatusOK, map[string]any{"resource": p.Entrada + "/mcp", "authorization_servers": []string{p.Emissor},
		"scopes_supported": []string{"openid", "profile"}, "bearer_methods_supported": []string{"header"}, "resource_name": "Porteiro"})
}

// chaves mostra só a metade pública: com ela a central confere a prova da entrada.
func (p Porta) chaves(w http.ResponseWriter, _ *http.Request) {
	responder(w, http.StatusOK, map[string]any{"keys": []negocio.ChavePublica{p.Chave}})
}

func saude(w http.ResponseWriter, _ *http.Request) {
	responder(w, http.StatusOK, map[string]string{"situacao": "ok"})
}

func responder(w http.ResponseWriter, codigo int, corpo any) {
	if w.Header().Get("Content-Type") == "" {
		w.Header().Set("Content-Type", "application/json")
	}
	w.WriteHeader(codigo)
	if err := json.NewEncoder(w).Encode(corpo); err != nil {
		slog.Error("resposta não enviada", "erro", err)
	}
}
