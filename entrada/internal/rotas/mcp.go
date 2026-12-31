package rotas

import (
	"context"
	"errors"
	"io"
	"log/slog"
	"maps"
	"net"
	"net/http"
	"strconv"
	"strings"
	"time"

	"app/internal/negocio"
)

const (
	tamanhoDoCorpo = 64 << 10
	// A IA recebe uma resposta em até 5 segundos, e a central sempre responde antes disto.
	esperaDaCentral = 4500 * time.Millisecond
	tenteDeNovo     = "Tente de novo daqui a pouco, com os mesmos dados e o mesmo id: nada é feito duas vezes."
)

// problema é o mesmo formato de erro da central.
type problema struct {
	Titulo  string `json:"title"`
	Codigo  int    `json:"status"`
	Detalhe string `json:"detail"`
	Motivo  string `json:"motivo,omitempty"`   // para outro programa ler
	VoltaEm string `json:"volta_em,omitempty"` // quando o teto do dia recomeça
}

// mcp confere, nesta ordem, o tamanho, o crachá e a frequência. Só o que passa chega à central.
func (p Porta) mcp(w http.ResponseWriter, r *http.Request) {
	corpo, ok := le(w, r, tamanhoDoCorpo)
	if !ok {
		return
	}
	ctx, solta := context.WithTimeout(r.Context(), esperaDaCentral)
	defer solta()
	cracha := doCabecalho(r.Header.Get("Authorization"))
	quem, err := p.Conferente.Confere(ctx, cracha)
	if err != nil {
		p.recusaCracha(w, r, err)
		return
	}
	if !p.cabe(w, r, quem, corpo) {
		return
	}
	resposta, err := p.Central.Repassa(ctx, cracha, negocio.Mensagem{Cabecalhos: r.Header, Corpo: corpo})
	if err != nil {
		slog.Error("a central não respondeu", "erro", err)
		recusar(w, http.StatusServiceUnavailable, "Sistema fora do ar", tenteDeNovo)
		return
	}
	maps.Copy(w.Header(), resposta.Cabecalhos)
	w.WriteHeader(resposta.Codigo)
	if _, err := w.Write(resposta.Corpo); err != nil {
		slog.Warn("resposta não enviada", "erro", err)
	}
}

// le já responde quando devolve falso. O que se diz grande demais nem é lido.
func le(w http.ResponseWriter, r *http.Request, maximo int64) ([]byte, bool) {
	var corpo []byte
	var err error
	if r.ContentLength <= maximo {
		corpo, err = io.ReadAll(io.LimitReader(r.Body, maximo+1))
	}
	switch {
	case r.ContentLength > maximo || int64(len(corpo)) > maximo:
		recusar(w, http.StatusRequestEntityTooLarge, "Corpo grande demais", "O limite é "+strconv.FormatInt(maximo>>10, 10)+" KB.")
	case err != nil:
		recusar(w, http.StatusBadRequest, "Dado errado", "O corpo não chegou inteiro.")
	default:
		return corpo, true
	}
	return nil, false
}

func doCabecalho(valor string) string {
	tipo, cracha, _ := strings.Cut(valor, " ")
	if !strings.EqualFold(tipo, "Bearer") {
		return ""
	}
	return strings.TrimSpace(cracha)
}

func (p Porta) recusaCracha(w http.ResponseWriter, r *http.Request, err error) {
	var ruim negocio.ErroDeCracha
	var lugar negocio.ErroDeLugar
	switch onde := `Bearer resource_metadata="` + p.Entrada + `/.well-known/oauth-protected-resource"`; {
	case errors.As(err, &lugar):
		p.Recusas.Conta("Crachá de "+lugar.Quem.IA+" usado no lugar errado", origem(r), lugar.Quem)
		recusar(w, http.StatusForbidden, "Sem permissão", "Este crachá não serve aqui.")
	case errors.As(err, &ruim) && r.Header.Get("Authorization") == "":
		p.Recusas.Conta("Chamada sem crachá", origem(r), negocio.Quem{})
		w.Header().Set("WWW-Authenticate", onde)
		recusar(w, http.StatusUnauthorized, "Crachá recusado", "Falta o crachá. Faça o login.")
	case errors.As(err, &ruim):
		p.Recusas.Conta("Crachá recusado: "+ruim.Motivo, origem(r), negocio.Quem{})
		w.Header().Set("WWW-Authenticate", onde+`, error="invalid_token"`)
		recusar(w, http.StatusUnauthorized, "Crachá recusado", "O crachá não vale. Entre de novo.")
	default:
		slog.Error("não consegui conferir um crachá", "erro", err)
		recusar(w, http.StatusServiceUnavailable, "Login fora do ar", "Não consegui conferir o crachá. Tente de novo.")
	}
}

// cabe conta a chamada. Se passou do limite, ou se ninguém sabe qual é, já responde.
func (p Porta) cabe(w http.ResponseWriter, r *http.Request, quem negocio.Quem, corpo []byte) bool {
	limite, sabe := p.Limite.Atual()
	if !sabe {
		recusar(w, http.StatusServiceUnavailable, "Sistema fora do ar", tenteDeNovo)
		return false
	}
	espera := p.Frequencia.Espera(quem, negocio.UsaFerramenta(corpo), limite)
	if espera <= 0 {
		return true
	}
	p.Recusas.Conta("Chamadas demais em um minuto", origem(r), quem)
	segundos := strconv.Itoa(int((espera + time.Second - 1) / time.Second))
	w.Header().Set("Retry-After", segundos)
	explica(w, problema{Titulo: "Chamadas demais", Codigo: http.StatusTooManyRequests, Detalhe: "Espere " + segundos + " segundos e tente de novo.", Motivo: "frequencia"})
	return false
}

// origem é o endereço da conexão. O que vier escrito num cabeçalho não conta: qualquer um escreve ali.
func origem(r *http.Request) string {
	endereco, _, err := net.SplitHostPort(r.RemoteAddr)
	if err != nil {
		return r.RemoteAddr
	}
	return endereco
}

func recusar(w http.ResponseWriter, codigo int, titulo, detalhe string) {
	explica(w, problema{Titulo: titulo, Codigo: codigo, Detalhe: detalhe})
}

func explica(w http.ResponseWriter, p problema) {
	w.Header().Set("Content-Type", "application/problem+json")
	responder(w, p.Codigo, p)
}
