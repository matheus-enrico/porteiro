// Package rotas recebe os pedidos HTTP e devolve as respostas.
package rotas

import (
	"encoding/json"
	"log/slog"
	"net/http"
)

// Novas devolve todas as rotas da aplicação.
func Novas() http.Handler {
	mux := http.NewServeMux()
	mux.HandleFunc("GET /saude", saude)
	// Pedido com mais de 1 MB é recusado: sem isto, o servidor guarda na memória o que vier.
	return http.MaxBytesHandler(mux, 1<<20)
}

func saude(w http.ResponseWriter, _ *http.Request) {
	responder(w, http.StatusOK, map[string]string{"situacao": "ok"})
}

func responder(w http.ResponseWriter, codigo int, corpo any) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(codigo)
	if err := json.NewEncoder(w).Encode(corpo); err != nil {
		slog.Error("resposta não enviada", "erro", err)
	}
}
