package main

import (
	"bytes"
	"crypto/ecdsa"
	"crypto/elliptic"
	"crypto/rand"
	"crypto/sha256"
	"crypto/sha512"
	"encoding/json"
	"io"
	"maps"
	"net/http"
	"net/http/httptest"
	"strings"
	"sync"
	"sync/atomic"
	"testing"
	"time"
)

// assistente mostra a chave pública e faz as provas, também as que o de verdade nunca faria.
type assistente struct {
	*httptest.Server
	t      *testing.T
	chave  *ecdsa.PrivateKey
	buscas atomic.Int32
}

func novoAssistente(t *testing.T) *assistente {
	t.Helper()
	a := &assistente{t: t, chave: novaChaveES384(t)}
	a.Server = httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, _ *http.Request) {
		a.buscas.Add(1)
		ponto, _ := a.chave.PublicKey.Bytes()
		_ = json.NewEncoder(w).Encode(map[string]any{"keys": []any{map[string]string{"kty": "EC", "crv": "P-384", "kid": "dele", "x": b64(ponto[1:49]), "y": b64(ponto[49:])}}})
	}))
	t.Cleanup(a.Close)
	return a
}

func novaChaveES384(t *testing.T) *ecdsa.PrivateKey {
	t.Helper()
	chave, err := ecdsa.GenerateKey(elliptic.P384(), rand.Reader)
	if err != nil {
		t.Fatal(err)
	}
	return chave
}

func (a *assistente) prova(muda map[string]any) string {
	return a.provaCom(a.chave, map[string]any{"alg": "ES384", "kid": "dele"}, muda)
}

func (a *assistente) provaCom(chave *ecdsa.PrivateKey, topo, muda map[string]any) string {
	a.t.Helper()
	dados := map[string]any{"iss": "assistente", "aud": "entrada", "exp": time.Now().Add(30 * time.Second).Unix()}
	maps.Copy(dados, muda)
	x, _ := json.Marshal(topo)
	y, _ := json.Marshal(dados)
	texto := b64(x) + "." + b64(y)
	inteiro := sha512.Sum384([]byte(texto))
	resumo := inteiro[:]
	if topo["alg"] == "ES256" {
		menor := sha256.Sum256([]byte(texto))
		resumo = menor[:]
	}
	r, s, err := ecdsa.Sign(rand.Reader, chave, resumo)
	if err != nil {
		a.t.Fatal(err)
	}
	return texto + "." + b64(append(r.FillBytes(make([]byte, 48)), s.FillBytes(make([]byte, 48))...))
}

type reservado struct {
	ID     string `json:"id"`
	Modelo string `json:"modelo"`
	Tokens int    `json:"tokens"`
	cracha string
}

type acertado struct {
	Entrada int `json:"tokens_entrada"`
	Saida   int `json:"tokens_saida"`
	Total   int `json:"total"`
}

// cofre faz o que a central faz com os gastos. Vazio, reserva tudo.
type cofre struct {
	trava     sync.Mutex
	recusa    func(w http.ResponseWriter) // no lugar de reservar
	perde     bool                        // faz, e a resposta se perde
	fora      bool                        // não aceita acerto
	reservas  []reservado
	acertos   map[string]acertado
	tentativa int
}

func (c *cofre) reserva(w http.ResponseWriter, r *http.Request) {
	c.trava.Lock()
	defer c.trava.Unlock()
	if c.recusa != nil {
		_, _ = io.Copy(io.Discard, r.Body)
		c.recusa(w)
		return
	}
	var lida reservado
	_ = json.NewDecoder(r.Body).Decode(&lida)
	lida.cracha = strings.TrimPrefix(r.Header.Get("Authorization"), "Bearer ")
	c.reservas = append(c.reservas, lida)
	if c.perde {
		panic(http.ErrAbortHandler)
	}
}

func (c *cofre) acerta(w http.ResponseWriter, r *http.Request) {
	c.trava.Lock()
	defer c.trava.Unlock()
	c.tentativa++
	var lido acertado
	_ = json.NewDecoder(r.Body).Decode(&lido)
	if c.fora {
		w.WriteHeader(http.StatusServiceUnavailable)
		return
	}
	if c.acertos == nil {
		c.acertos = map[string]acertado{}
	}
	c.acertos[r.PathValue("id")] = lido
	w.WriteHeader(http.StatusNoContent)
}

func (c *cofre) muda(f func(c *cofre)) {
	c.trava.Lock()
	defer c.trava.Unlock()
	f(c)
}

func (c *cofre) como() ([]reservado, map[string]acertado) {
	c.trava.Lock()
	defer c.trava.Unlock()
	return append([]reservado(nil), c.reservas...), maps.Clone(c.acertos)
}

const chaveDeMentira = "chave-de-mentira-0123456789"

// geminiFalso responde como a documentação da API Interactions diz.
type geminiFalso struct {
	*httptest.Server
	pedidos  atomic.Int32
	trava    sync.Mutex
	ultimo   http.Header
	corpo    []byte
	responde http.HandlerFunc
}

const respostaDoGemini = `{"id":"v1_x","status":"requires_action","model":"gemini-3.5-flash-lite","steps":[{"type":"thought","signature":"Ab+/=="},` +
	`{"type":"function_call","id":"c1","name":"consultar_pedido","arguments":{"pedido":120}}],` +
	`"usage":{"total_input_tokens":900,"total_output_tokens":40,"total_thought_tokens":25,"total_tool_use_tokens":5,"total_tokens":970}}`

func novoGemini(t *testing.T) *geminiFalso {
	t.Helper()
	g := &geminiFalso{responde: func(w http.ResponseWriter, _ *http.Request) { _, _ = io.WriteString(w, respostaDoGemini) }}
	g.Server = httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		g.pedidos.Add(1)
		corpo, _ := io.ReadAll(r.Body)
		g.trava.Lock()
		g.ultimo, g.corpo = r.Header.Clone(), corpo
		responde := g.responde
		g.trava.Unlock()
		responde(w, r)
	}))
	t.Cleanup(g.Close)
	return g
}

func (g *geminiFalso) devolve(codigo int, corpo string) {
	g.trava.Lock()
	defer g.trava.Unlock()
	g.responde = func(w http.ResponseWriter, _ *http.Request) {
		w.WriteHeader(codigo)
		_, _ = io.WriteString(w, corpo)
	}
}

func cenaComGemini(t *testing.T) (*cena, *geminiFalso) {
	t.Helper()
	g := novoGemini(t)
	return novaCenaComModelo(t, novoKeycloak(t), doGemini{endereco: g.URL, chave: chaveDeMentira, modelo: "gemini-3.5-flash-lite"}), g
}

const ferramentaDeConsulta = `{"type":"function","name":"consultar_pedido","description":"Diz a situação.","parameters":{"type":"object","properties":{"pedido":{"type":"integer"}}}}`

// perguntaSobre é a pergunta que o assistente faria com uma mensagem só.
func perguntaSobre(mensagem string, ferramentas ...string) string {
	texto, _ := json.Marshal(mensagem)
	var b bytes.Buffer
	b.WriteString(`{"instrucoes":"Você é o assistente.","conversa":[{"type":"user_input","content":[{"type":"text","text":`)
	b.Write(texto)
	b.WriteString(`}]}],"ferramentas":[` + strings.Join(ferramentas, ",") + `]}`)
	return b.String()
}

func (c *cena) crachaDoAssistente() string {
	return c.keycloak.cracha(c.t, "bruno", map[string]any{"azp": "assistente"})
}

func (c *cena) pergunta(corpo string) resposta {
	c.t.Helper()
	return c.perguntaCom(c.provas.prova(nil), c.crachaDoAssistente(), corpo)
}

func (c *cena) perguntaCom(prova, cracha, corpo string) resposta {
	c.t.Helper()
	return c.manda(http.MethodPost, "/modelo", map[string]string{"X-Prova": prova, "Authorization": "Bearer " + cracha, "Content-Type": "application/json"}, strings.NewReader(corpo))
}
