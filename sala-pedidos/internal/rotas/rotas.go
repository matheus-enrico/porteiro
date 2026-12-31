// Package rotas recebe os pedidos HTTP e devolve as respostas.
package rotas

import (
	"context"
	"encoding/json"
	"errors"
	"log/slog"
	"net/http"
	"regexp"
	"strconv"

	"app/internal/negocio"
)

// Ninguém manda corpo para esta sala. O limite é o do projeto inteiro.
const tamanhoMaximo = 64 << 10

var numeroDePedido = regexp.MustCompile(`^[1-9]\d{0,9}$`)

// Banco é o que as rotas precisam saber dele: se responde.
type Banco interface {
	PingContext(ctx context.Context) error
}

// Pedidos busca um pedido da loja.
type Pedidos interface {
	Busca(ctx context.Context, numero int64) (negocio.Pedido, error)
}

// Porteiro diz se a prova é da central e para esta sala.
type Porteiro interface {
	Confere(ctx context.Context, prova string) error
}

// Novas devolve todas as rotas da aplicação.
func Novas(banco Banco, pedidos Pedidos, porteiro Porteiro) http.Handler {
	mux := http.NewServeMux()
	mux.HandleFunc("GET /saude", saude(banco))
	mux.HandleFunc("GET /pedidos/{numero}", soComProva(porteiro, pedido(pedidos)))
	return ateOTamanho(mux)
}

// ateOTamanho recusa pelo tamanho declarado, sem ler nada. A central sempre o declara: sem ele, também é recusado.
func ateOTamanho(depois http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.ContentLength < 0 || r.ContentLength > tamanhoMaximo {
			recusar(w, http.StatusRequestEntityTooLarge, "o corpo passa de 64 KB, ou não diz o tamanho")
			return
		}
		depois.ServeHTTP(w, r)
	})
}

func saude(banco Banco) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		if err := banco.PingContext(r.Context()); err != nil {
			slog.Error("banco não respondeu", "erro", err)
			responder(w, http.StatusServiceUnavailable, map[string]string{"situacao": "sem banco"})
			return
		}
		responder(w, http.StatusOK, map[string]string{"situacao": "ok"})
	}
}

// soComProva vem antes de tudo: sem a prova, nem o número é lido.
func soComProva(porteiro Porteiro, depois http.HandlerFunc) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		if err := porteiro.Confere(r.Context(), r.Header.Get("X-Prova")); err != nil {
			slog.Warn("chamada recusada", "motivo", err)
			recusar(w, http.StatusUnauthorized, "esta sala só atende a central")
			return
		}
		depois(w, r)
	}
}

type pedidoNaResposta struct {
	Numero   int64  `json:"numero"`
	Situacao string `json:"situacao"`
	Data     string `json:"data"`
	Valor    string `json:"valor"`
}

func pedido(pedidos Pedidos) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		escrito := r.PathValue("numero")
		numero, err := strconv.ParseInt(escrito, 10, 64)
		if err != nil || !numeroDePedido.MatchString(escrito) {
			recusar(w, http.StatusBadRequest, "o número do pedido só tem algarismos, como 120")
			return
		}
		achado, err := pedidos.Busca(r.Context(), numero)
		switch {
		case errors.Is(err, negocio.ErrNaoEncontrado):
			recusar(w, http.StatusNotFound, "pedido não encontrado")
		case err != nil:
			slog.Error("pedido não lido", "erro", err)
			recusar(w, http.StatusServiceUnavailable, "tente de novo daqui a pouco")
		default:
			responder(w, http.StatusOK, pedidoNaResposta(achado))
		}
	}
}

func recusar(w http.ResponseWriter, codigo int, erro string) {
	responder(w, codigo, map[string]string{"erro": erro})
}

func responder(w http.ResponseWriter, codigo int, corpo any) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(codigo)
	if err := json.NewEncoder(w).Encode(corpo); err != nil {
		slog.Error("resposta não enviada", "erro", err)
	}
}
