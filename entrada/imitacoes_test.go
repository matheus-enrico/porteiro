package main

import (
	"crypto"
	"crypto/rand"
	"crypto/rsa"
	"crypto/sha256"
	"encoding/base64"
	"encoding/json"
	"fmt"
	"io"
	"maps"
	"math/big"
	"net/http"
	"net/http/httptest"
	"sync"
	"sync/atomic"
	"testing"
	"time"

	"app/internal/dados"
	"app/internal/negocio"
)

func b64(b []byte) string { return base64.RawURLEncoding.EncodeToString(b) }

func novaChave(t *testing.T) *rsa.PrivateKey {
	t.Helper()
	chave, err := rsa.GenerateKey(rand.Reader, 2048)
	if err != nil {
		t.Fatal(err)
	}
	return chave
}

// keycloak responde só o que a entrada pergunta ao de verdade, e assina o que ele nunca assinaria.
type keycloak struct {
	*httptest.Server
	emissor string // o nome que ele dá a si mesmo: de fora, pode não ser o endereço por onde a entrada o acha
	chave   *rsa.PrivateKey
	nome    atomic.Value
	buscas  atomic.Int32
	modo    atomic.Int32 // 0 responde, 1 está fora, 2 aceita e não responde
}

func novoKeycloak(t *testing.T) *keycloak {
	t.Helper()
	k := &keycloak{chave: novaChave(t)}
	k.nome.Store("chave")
	mux := http.NewServeMux()
	mux.HandleFunc("GET /.well-known/openid-configuration", func(w http.ResponseWriter, r *http.Request) {
		k.buscas.Add(1)
		switch k.modo.Load() {
		case 1:
			w.WriteHeader(http.StatusServiceUnavailable)
		case 2:
			<-r.Context().Done()
		default:
			_ = json.NewEncoder(w).Encode(map[string]string{"issuer": k.emissor, "jwks_uri": k.URL + "/chaves"})
		}
	})
	mux.HandleFunc("GET /chaves", func(w http.ResponseWriter, _ *http.Request) {
		publica := map[string]string{"kty": "RSA", "use": "sig", "kid": k.nome.Load().(string), "n": b64(k.chave.N.Bytes()), "e": b64(big.NewInt(int64(k.chave.E)).Bytes())}
		cifrar := maps.Clone(publica)
		cifrar["use"], cifrar["kid"] = "enc", "cifrar"
		_ = json.NewEncoder(w).Encode(map[string]any{"keys": []any{map[string]string{"kty": "EC", "kid": "outra"}, cifrar, publica}})
	})
	k.Server = httptest.NewServer(mux)
	k.emissor = k.URL
	t.Cleanup(k.Close)
	return k
}

func (k *keycloak) certo(pessoa string) map[string]any {
	return map[string]any{"iss": k.emissor, "aud": "central-mcp", "azp": "claude-code", "preferred_username": pessoa, "exp": time.Now().Add(5 * time.Minute).Unix()}
}

func assina(t *testing.T, chave *rsa.PrivateKey, topo, dados map[string]any) string {
	t.Helper()
	a, _ := json.Marshal(topo)
	b, _ := json.Marshal(dados)
	texto := b64(a) + "." + b64(b)
	resumo := sha256.Sum256([]byte(texto))
	assinatura, err := rsa.SignPKCS1v15(nil, chave, crypto.SHA256, resumo[:])
	if err != nil {
		t.Fatal(err)
	}
	return texto + "." + b64(assinatura)
}

// cracha é um bom, com o que o teste mudar. Um valor nulo tira o campo.
func (k *keycloak) cracha(t *testing.T, pessoa string, muda map[string]any) string {
	t.Helper()
	dados := k.certo(pessoa)
	maps.Copy(dados, muda)
	maps.DeleteFunc(dados, func(_ string, v any) bool { return v == nil })
	return assina(t, k.chave, map[string]any{"alg": "RS256", "typ": "JWT", "kid": k.nome.Load()}, dados)
}

type envio struct {
	ID      string `json:"id"`
	Recusas []struct {
		Minuto     time.Time `json:"minuto"`
		Motivo     string    `json:"motivo"`
		Origem     string    `json:"origem"`
		Pessoa     string    `json:"pessoa"`
		IA         string    `json:"ia"`
		Quantidade int       `json:"quantidade"`
	} `json:"recusas"`
}

// central faz o que a de verdade faz com a entrada: só atende com a prova, diz o limite e guarda as recusas.
type central struct {
	*httptest.Server
	t       *testing.T
	limite  atomic.Int32
	muda    atomic.Bool // aceita e não responde
	perde   atomic.Bool // faz, e a resposta se perde
	mcp     atomic.Int32
	pedidos atomic.Int32
	trava   sync.Mutex
	envios  []envio
	ultimo  *http.Request
	corpo   string
	atende  http.HandlerFunc
	cofre   cofre
}

func novaCentral(t *testing.T) *central {
	t.Helper()
	c := &central{t: t}
	c.limite.Store(60)
	c.atende = func(w http.ResponseWriter, _ *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		_, _ = io.WriteString(w, `{"jsonrpc":"2.0","id":1,"result":{}}`)
	}
	mux := http.NewServeMux()
	mux.HandleFunc("GET /interno/regras", func(w http.ResponseWriter, _ *http.Request) {
		_, _ = fmt.Fprintf(w, `{"chamadas_por_minuto":%d}`, c.limite.Load())
	})
	mux.HandleFunc("POST /interno/recusas", c.recebe)
	mux.HandleFunc("POST /interno/gastos", c.cofre.reserva)
	mux.HandleFunc("POST /interno/gastos/{id}/acertar", c.cofre.acerta)
	mux.HandleFunc("POST /mcp", func(w http.ResponseWriter, r *http.Request) {
		c.mcp.Add(1)
		corpo, _ := io.ReadAll(r.Body)
		c.trava.Lock()
		c.ultimo, c.corpo = r, string(corpo)
		c.trava.Unlock()
		c.atende(w, r)
	})
	c.Server = httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		c.pedidos.Add(1)
		if c.muda.Load() {
			_, _ = io.Copy(io.Discard, r.Body)
			<-r.Context().Done()
			return
		}
		if r.Header.Get("X-Prova") == "" {
			t.Error("a entrada chamou a central sem a prova")
		}
		mux.ServeHTTP(w, r)
	}))
	t.Cleanup(c.Close)
	return c
}

func (c *central) recebe(w http.ResponseWriter, r *http.Request) {
	var lido envio
	if err := json.NewDecoder(r.Body).Decode(&lido); err != nil {
		c.t.Error(err)
	}
	c.trava.Lock()
	c.envios = append(c.envios, lido)
	c.trava.Unlock()
	if c.perde.Load() {
		panic(http.ErrAbortHandler)
	}
	w.WriteHeader(http.StatusNoContent)
}

func (c *central) recebidos() []envio {
	c.trava.Lock()
	defer c.trava.Unlock()
	return append([]envio(nil), c.envios...)
}

// cena é a entrada inteira entre um Keycloak e uma central de mentira.
type cena struct {
	t        *testing.T
	keycloak *keycloak
	central  *central
	provas   *assistente
	entrada  aplicacao
	porta    *httptest.Server
}

func novaCena(t *testing.T) *cena {
	t.Helper()
	return novaCenaCom(t, novoKeycloak(t))
}

func novaCenaCom(t *testing.T, k *keycloak) *cena {
	t.Helper()
	return novaCenaComModelo(t, k, doGemini{})
}

func novaCenaComModelo(t *testing.T, k *keycloak, g doGemini) *cena {
	t.Helper()
	c := &cena{t: t, keycloak: k, central: novaCentral(t), provas: novoAssistente(t)}
	var err error
	c.entrada, err = monta(enderecos{entrada: "http://entrada.exemplo", central: c.central.URL, assistente: c.provas.URL, emissor: c.keycloak.emissor, keycloak: c.keycloak.URL}, g)
	if err != nil {
		t.Fatal(err)
	}
	c.porta = httptest.NewServer(c.entrada.rotas)
	t.Cleanup(c.porta.Close)
	c.entrada.limite.Guarda(60)
	return c
}

func (c *cena) mandaRecusas() { c.entrada.recusas.Manda(c.t.Context(), c.entrada.central) }

type resposta struct {
	codigo     int
	cabecalhos http.Header
	corpo      string
}

const consulta = `{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"consultar_pedido","arguments":{"pedido":120}}}`

func (c *cena) manda(metodo, caminho string, cabecalhos map[string]string, corpo io.Reader) resposta {
	c.t.Helper()
	pedido, err := http.NewRequestWithContext(c.t.Context(), metodo, c.porta.URL+caminho, corpo)
	if err != nil {
		c.t.Fatal(err)
	}
	for nome, valor := range cabecalhos {
		pedido.Header.Set(nome, valor)
	}
	r, err := http.DefaultClient.Do(pedido)
	if err != nil {
		c.t.Fatal(err)
	}
	defer func() { _ = r.Body.Close() }()
	lido, err := io.ReadAll(r.Body)
	if err != nil {
		c.t.Fatal(err)
	}
	return resposta{r.StatusCode, r.Header, string(lido)}
}

var (
	_ negocio.Central       = dados.Central{}
	_ negocio.FonteDeChaves = dados.Keycloak{}
)

var quemNinguem = negocio.Quem{}
