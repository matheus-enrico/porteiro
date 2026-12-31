package rotas_test

import (
	"context"
	"crypto/ecdsa"
	"crypto/elliptic"
	"crypto/rand"
	"crypto/sha256"
	"encoding/base64"
	"encoding/json"
	"errors"
	"io"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"

	"app/internal/dados"
	"app/internal/dados/bancoteste"
	"app/internal/negocio"
	"app/internal/rotas"
)

const pedido120 = `{"numero":120,"situacao":"entregue","data":"2026-12-02","valor":"480.00"}`

// central imita a de verdade: assina provas e mostra a chave pública em /interno/chaves.
type central struct {
	*httptest.Server
	chave  *ecdsa.PrivateKey
	kid    string
	buscas int
}

func novaCentral(t *testing.T) *central {
	t.Helper()
	c := &central{}
	c.reinicia(t, "k1")
	c.Server = httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path != "/interno/chaves" {
			http.NotFound(w, r)
			return
		}
		c.buscas++
		ponto, _ := c.chave.PublicKey.Bytes()
		_ = json.NewEncoder(w).Encode(map[string]any{"keys": []any{map[string]string{
			"kty": "EC", "crv": "P-256", "use": "sig", "alg": "ES256", "kid": c.kid, "x": b64(ponto[1:33]), "y": b64(ponto[33:]),
		}}})
	}))
	t.Cleanup(c.Close)
	return c
}

// reinicia troca a chave, como quando a central sobe de novo.
func (c *central) reinicia(t *testing.T, kid string) {
	t.Helper()
	chave, err := ecdsa.GenerateKey(elliptic.P256(), rand.Reader)
	if err != nil {
		t.Fatal(err)
	}
	c.chave, c.kid = chave, kid
}

func (c *central) prova(t *testing.T, muda map[string]any) string {
	t.Helper()
	dados := map[string]any{"iss": "central", "aud": "sala-pedidos", "exp": time.Now().Add(30 * time.Second).Unix()}
	for campo, valor := range muda {
		dados[campo] = valor
	}
	return assina(t, c.chave, map[string]any{"alg": "ES256", "kid": c.kid}, dados)
}

func assina(t *testing.T, chave *ecdsa.PrivateKey, cabeca, dados map[string]any) string {
	t.Helper()
	a, _ := json.Marshal(cabeca)
	b, _ := json.Marshal(dados)
	texto := b64(a) + "." + b64(b)
	resumo := sha256.Sum256([]byte(texto))
	r, s, err := ecdsa.Sign(rand.Reader, chave, resumo[:])
	if err != nil {
		t.Fatal(err)
	}
	assinatura := make([]byte, 64)
	r.FillBytes(assinatura[:32])
	s.FillBytes(assinatura[32:])
	return texto + "." + b64(assinatura)
}

func b64(b []byte) string { return base64.RawURLEncoding.EncodeToString(b) }

func sala(t *testing.T, c *central) http.Handler {
	t.Helper()
	banco := bancoteste.Novo(t)
	return rotas.Novas(banco, dados.Pedidos{Banco: banco}, negocio.NovoPorteiro("central", "sala-pedidos", dados.NovasChaves(c.URL)))
}

func pedir(t *testing.T, aplicacao http.Handler, metodo, caminho, prova string) (int, string) {
	t.Helper()
	pedido := httptest.NewRequestWithContext(t.Context(), metodo, caminho, nil)
	if prova != "" {
		pedido.Header.Set("X-Prova", prova)
	}
	resposta := httptest.NewRecorder()
	aplicacao.ServeHTTP(resposta, pedido)
	return resposta.Code, strings.TrimSpace(resposta.Body.String())
}

func TestRespondeQueEstaNoArComOBancoLigado(t *testing.T) {
	codigo, corpo := pedir(t, sala(t, novaCentral(t)), http.MethodGet, "/saude", "")

	if codigo != http.StatusOK || corpo != `{"situacao":"ok"}` {
		t.Fatalf("veio %d %s", codigo, corpo)
	}
}

func TestAvisaQuandoOBancoCai(t *testing.T) {
	c := novaCentral(t)
	banco := bancoteste.Novo(t)
	_ = banco.Close()
	aplicacao := rotas.Novas(banco, dados.Pedidos{Banco: banco}, negocio.NovoPorteiro("central", "sala-pedidos", dados.NovasChaves(c.URL)))

	if codigo, corpo := pedir(t, aplicacao, http.MethodGet, "/saude", ""); codigo != http.StatusServiceUnavailable || corpo != `{"situacao":"sem banco"}` {
		t.Fatalf("veio %d %s", codigo, corpo)
	}
	codigo, corpo := pedir(t, aplicacao, http.MethodGet, "/pedidos/120", c.prova(t, nil))
	if codigo != http.StatusServiceUnavailable || strings.Contains(corpo, "sql") {
		t.Fatalf("veio %d %s", codigo, corpo)
	}
}

func TestMostraOPedidoSoComAProvaDaCentral(t *testing.T) {
	c := novaCentral(t)
	aplicacao := sala(t, c)
	casos := []struct {
		nome, metodo, caminho string
		codigo                int
		corpo                 string
	}{
		{"o pedido", http.MethodGet, "/pedidos/120", http.StatusOK, pedido120},
		{"não existe", http.MethodGet, "/pedidos/9999999999", http.StatusNotFound, ""},
		{"número errado", http.MethodGet, "/pedidos/12a", http.StatusBadRequest, ""},
		{"número grande demais", http.MethodGet, "/pedidos/99999999999999999999", http.StatusBadRequest, ""},
		{"código no lugar do número", http.MethodGet, "/pedidos/1%20or%201=1", http.StatusBadRequest, ""},
		{"rota que não existe", http.MethodGet, "/pedidos", http.StatusNotFound, ""},
		{"método errado", http.MethodPost, "/pedidos/120", http.StatusMethodNotAllowed, ""},
	}
	for _, caso := range casos {
		t.Run(caso.nome, func(t *testing.T) {
			codigo, corpo := pedir(t, aplicacao, caso.metodo, caso.caminho, c.prova(t, nil))
			if codigo != caso.codigo || (caso.corpo != "" && corpo != caso.corpo) {
				t.Fatalf("veio %d %s", codigo, corpo)
			}
		})
	}
	if c.buscas != 1 {
		t.Errorf("buscou a chave %d vezes: ela fica guardada", c.buscas)
	}
}

func TestCorpoAcimaDe64KBNemELido(t *testing.T) {
	c := novaCentral(t)
	servidor := httptest.NewServer(sala(t, c))
	defer servidor.Close()
	casos := []struct {
		nome   string
		corpo  io.Reader
		codigo int
	}{
		{"no limite", strings.NewReader(strings.Repeat("x", 64<<10)), http.StatusOK},
		{"um byte a mais", strings.NewReader(strings.Repeat("x", 64<<10+1)), http.StatusRequestEntityTooLarge},
		{"sem dizer o tamanho", io.MultiReader(strings.NewReader(strings.Repeat("x", 64<<10+1))), http.StatusRequestEntityTooLarge},
	}
	for _, caso := range casos {
		t.Run(caso.nome, func(t *testing.T) {
			pedido, err := http.NewRequestWithContext(t.Context(), http.MethodGet, servidor.URL+"/pedidos/120", caso.corpo)
			if err != nil {
				t.Fatal(err)
			}
			pedido.Header.Set("X-Prova", c.prova(t, nil))
			resposta, err := servidor.Client().Do(pedido)
			if err != nil {
				t.Fatal(err)
			}
			defer func() { _ = resposta.Body.Close() }()
			if resposta.StatusCode != caso.codigo {
				t.Fatalf("veio %d", resposta.StatusCode)
			}
		})
	}
}

// Regra 6 de nunca.txt: salaSoObedeceACentral. A outra metade está na sala-reembolsos.
func TestSalaSoObedeceACentral(t *testing.T) {
	c := novaCentral(t)
	aplicacao := sala(t, c)
	falsa, err := ecdsa.GenerateKey(elliptic.P256(), rand.Reader)
	if err != nil {
		t.Fatal(err)
	}
	certos := map[string]any{"iss": "central", "aud": "sala-pedidos", "exp": time.Now().Add(30 * time.Second).Unix()}
	boa := c.prova(t, nil)
	pedacos := strings.Split(boa, ".")
	casos := map[string]string{
		"sem prova":                  "",
		"texto qualquer":             "abc",
		"três pedaços sem sentido":   "a.b.c",
		"vencida":                    c.prova(t, map[string]any{"exp": time.Now().Add(-time.Second).Unix()}),
		"sem prazo":                  c.prova(t, map[string]any{"exp": nil}),
		"com prazo longo demais":     c.prova(t, map[string]any{"exp": time.Now().Add(time.Hour).Unix()}),
		"feita para a outra sala":    c.prova(t, map[string]any{"aud": "sala-reembolsos"}),
		"feita por outro programa":   c.prova(t, map[string]any{"iss": "entrada"}),
		"assinada por outra chave":   assina(t, falsa, map[string]any{"alg": "ES256", "kid": c.kid}, certos),
		"chave que não existe":       assina(t, falsa, map[string]any{"alg": "ES256", "kid": "outra"}, certos),
		"diz que não tem assinatura": b64([]byte(`{"alg":"none","kid":"`+c.kid+`"}`)) + "." + pedacos[1] + ".",
		"outro algoritmo":            assina(t, c.chave, map[string]any{"alg": "HS256", "kid": c.kid}, certos),
		"dados trocados":             pedacos[0] + "." + b64([]byte(`{"iss":"central","aud":"sala-pedidos","exp":9999999999}`)) + "." + pedacos[2],
		"assinatura cortada":         boa[:len(boa)-10],
	}
	for nome, prova := range casos {
		t.Run(nome, func(t *testing.T) {
			codigo, corpo := pedir(t, aplicacao, http.MethodGet, "/pedidos/120", prova)
			if codigo != http.StatusUnauthorized || strings.Contains(corpo, "480") {
				t.Fatalf("veio %d %s", codigo, corpo)
			}
		})
	}
	// O crachá de uma pessoa vai em outro cabeçalho, e não serve de nada aqui.
	pedido := httptest.NewRequestWithContext(t.Context(), http.MethodGet, "/pedidos/120", nil)
	pedido.Header.Set("Authorization", "Bearer "+boa)
	resposta := httptest.NewRecorder()
	aplicacao.ServeHTTP(resposta, pedido)
	if resposta.Code != http.StatusUnauthorized {
		t.Fatalf("veio %d", resposta.Code)
	}
}

func TestACentralReiniciadaFuncionaNaChamadaSeguinte(t *testing.T) {
	c := novaCentral(t)
	aplicacao := sala(t, c)
	antiga := c.prova(t, nil)
	if codigo, _ := pedir(t, aplicacao, http.MethodGet, "/pedidos/120", antiga); codigo != http.StatusOK {
		t.Fatalf("veio %d", codigo)
	}
	c.reinicia(t, "k2")

	if codigo, corpo := pedir(t, aplicacao, http.MethodGet, "/pedidos/120", c.prova(t, nil)); codigo != http.StatusOK || corpo != pedido120 {
		t.Fatalf("veio %d %s", codigo, corpo)
	}
}

func TestProvasInventadasNaoViramUmAtaqueACentral(t *testing.T) {
	c := novaCentral(t)
	aplicacao := sala(t, c)
	for range 50 {
		prova := assina(t, c.chave, map[string]any{"alg": "ES256", "kid": rand.Text()}, map[string]any{"iss": "central"})
		if codigo, _ := pedir(t, aplicacao, http.MethodGet, "/pedidos/120", prova); codigo != http.StatusUnauthorized {
			t.Fatalf("veio %d", codigo)
		}
	}
	if c.buscas > 2 {
		t.Errorf("a central recebeu %d buscas", c.buscas)
	}
	// A chave que já se conhece continua valendo no meio do ataque.
	if codigo, _ := pedir(t, aplicacao, http.MethodGet, "/pedidos/120", c.prova(t, nil)); codigo != http.StatusOK {
		t.Fatalf("veio %d", codigo)
	}
}

func TestSemACentralNinguemEntra(t *testing.T) {
	c := novaCentral(t)
	aplicacao := sala(t, c)
	c.Close()

	if codigo, _ := pedir(t, aplicacao, http.MethodGet, "/pedidos/120", c.prova(t, nil)); codigo != http.StatusUnauthorized {
		t.Fatalf("veio %d", codigo)
	}
}

type chavesFixas struct {
	vezes int
}

func (c *chavesFixas) Busca(context.Context) (map[string]*ecdsa.PublicKey, error) {
	c.vezes++
	return nil, errors.New("fora do ar")
}

func TestDepoisDaJanelaVoltaAPerguntar(t *testing.T) {
	chaves := &chavesFixas{}
	agora := time.Now()
	porteiro := negocio.NovoPorteiro("central", "sala-pedidos", chaves)
	porteiro.Agora = func() time.Time { return agora }
	prova := b64([]byte(`{"alg":"ES256","kid":"x"}`)) + ".e30." + b64(make([]byte, 64))
	for range 5 {
		_ = porteiro.Confere(t.Context(), prova)
	}
	agora = agora.Add(31 * time.Second)
	_ = porteiro.Confere(t.Context(), prova)

	if chaves.vezes != 3 {
		t.Fatalf("perguntou %d vezes, e não 2 e mais 1", chaves.vezes)
	}
}
