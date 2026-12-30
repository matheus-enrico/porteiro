package main

import (
	"crypto/ecdsa"
	"crypto/elliptic"
	"crypto/sha256"
	"encoding/base64"
	"encoding/json"
	"io"
	"math/big"
	"net/http"
	"strconv"
	"strings"
	"sync"
	"testing"
	"time"
)

func (c *cena) usa(cracha, corpo string) resposta {
	c.t.Helper()
	return c.manda(http.MethodPost, "/mcp", map[string]string{"Authorization": "Bearer " + cracha, "Content-Type": "application/json"}, strings.NewReader(corpo))
}

func confereCodigo(t *testing.T, r resposta, esperado int) {
	t.Helper()
	if r.codigo != esperado {
		t.Fatalf("esperava %d, veio %d: %s", esperado, r.codigo, r.corpo)
	}
}

// umaRecusa manda o que houver à central e exige que seja uma só, com este motivo.
func (c *cena) umaRecusa(motivo, pessoa string) {
	c.t.Helper()
	antes := len(c.central.recebidos())
	c.mandaRecusas()
	envios := c.central.recebidos()[antes:]
	if len(envios) != 1 || len(envios[0].Recusas) != 1 {
		c.t.Fatalf("esperava uma recusa, veio %+v", envios)
	}
	r := envios[0].Recusas[0]
	if r.Motivo != motivo || r.Pessoa != pessoa || r.Origem != "127.0.0.1" || r.Quantidade != 1 {
		c.t.Fatalf("esperava %q de %q, veio %+v", motivo, pessoa, r)
	}
}

func TestDizQueEstaNoArEMostraSoAChavePublica(t *testing.T) {
	c := novaCena(t)
	if r := c.manda(http.MethodGet, "/saude", nil, nil); r.codigo != 200 || strings.TrimSpace(r.corpo) != `{"situacao":"ok"}` {
		t.Fatalf("veio %+v", r)
	}
	r := c.manda(http.MethodGet, "/interno/chaves", nil, nil)
	var lidas struct {
		Chaves []map[string]string `json:"keys"`
	}
	if err := json.Unmarshal([]byte(r.corpo), &lidas); err != nil || len(lidas.Chaves) != 1 {
		t.Fatalf("veio %s", r.corpo)
	}
	if chave := lidas.Chaves[0]; chave["kty"] != "EC" || chave["crv"] != "P-256" || chave["kid"] == "" || chave["d"] != "" {
		t.Fatalf("chave inesperada: %v", chave)
	}
}

func TestSemCrachaMostraOndeEntrar(t *testing.T) {
	c := novaCena(t)
	r := c.manda(http.MethodPost, "/mcp", nil, strings.NewReader(consulta))
	confereCodigo(t, r, 401)
	if aviso := r.cabecalhos.Get("WWW-Authenticate"); aviso != `Bearer resource_metadata="http://entrada.exemplo/.well-known/oauth-protected-resource"` {
		t.Fatalf("veio %s", aviso)
	}
	c.umaRecusa("Chamada sem crachá", "")

	onde := c.manda(http.MethodGet, "/.well-known/oauth-protected-resource", nil, nil)
	var lido struct {
		Recurso  string   `json:"resource"`
		Entradas []string `json:"authorization_servers"`
		Escopos  []string `json:"scopes_supported"`
	}
	if err := json.Unmarshal([]byte(onde.corpo), &lido); err != nil {
		t.Fatal(err)
	}
	if lido.Recurso != "http://entrada.exemplo/mcp" || len(lido.Entradas) != 1 || lido.Entradas[0] != c.keycloak.URL || len(lido.Escopos) != 2 {
		t.Fatalf("veio %s", onde.corpo)
	}
}

func TestCrachaQueNaoValeRecebe401ENaoChegaACentral(t *testing.T) {
	c := novaCena(t)
	k := c.keycloak
	const torto = "assinatura ou formato inválido"
	topo := map[string]any{"alg": "RS256", "typ": "JWT", "kid": "chave"}
	bom := k.cracha(t, "ana", nil)
	pedacos := strings.Split(bom, ".")
	casos := map[string]struct{ cracha, motivo string }{
		"vencido":                {k.cracha(t, "ana", map[string]any{"exp": time.Now().Add(-time.Second).Unix()}), "vencido"},
		"ainda não vale":         {k.cracha(t, "ana", map[string]any{"nbf": time.Now().Add(time.Minute).Unix()}), "vencido"},
		"de outro emissor":       {k.cracha(t, "ana", map[string]any{"iss": "http://outro.example"}), "de outro emissor"},
		"para outro sistema":     {k.cracha(t, "ana", map[string]any{"aud": "outro-sistema"}), "feito para outro sistema"},
		"para o endereço antigo": {k.cracha(t, "ana", map[string]any{"aud": c.central.URL + "/mcp"}), "feito para outro sistema"},
		"sem destino":            {k.cracha(t, "ana", map[string]any{"aud": nil}), "feito para outro sistema"},
		"sem prazo":              {k.cracha(t, "ana", map[string]any{"exp": nil}), "sem prazo ou sem pessoa"},
		"sem pessoa":             {k.cracha(t, "", nil), "sem prazo ou sem pessoa"},
		"sem IA":                 {k.cracha(t, "ana", map[string]any{"azp": nil}), "sem prazo ou sem pessoa"},
		"assinado por outro":     {assina(t, novaChave(t), topo, k.certo("ana")), torto},
		"sem assinatura":         {b64([]byte(`{"alg":"none"}`)) + "." + pedacos[1] + ".", torto},
		"chave pública no HMAC":  {assina(t, k.chave, map[string]any{"alg": "HS256", "kid": "chave"}, k.certo("ana")), torto},
		"chave de cifrar":        {assina(t, k.chave, map[string]any{"alg": "RS256", "kid": "cifrar"}, k.certo("ana")), torto},
		"de outro tipo":          {assina(t, k.chave, map[string]any{"alg": "RS256", "kid": "chave", "typ": "logout+jwt"}, k.certo("ana")), torto},
		"com exigência a mais":   {assina(t, k.chave, map[string]any{"alg": "RS256", "kid": "chave", "crit": []string{"x"}}, k.certo("ana")), torto},
		"dados trocados":         {pedacos[0] + "." + b64([]byte(`{"preferred_username":"elisa"}`)) + "." + pedacos[2], torto},
		"qualquer coisa":         {"qualquer.coisa", torto},
		"enorme":                 {strings.Repeat("a", 20_000) + ".b.c", torto},
	}
	for nome, caso := range casos {
		t.Run(nome, func(t *testing.T) {
			r := c.usa(caso.cracha, consulta)
			confereCodigo(t, r, 401)
			if aviso := r.cabecalhos.Get("WWW-Authenticate"); !strings.Contains(aviso, "resource_metadata=") || !strings.Contains(aviso, `error="invalid_token"`) {
				t.Fatalf("veio %s", aviso)
			}
			c.umaRecusa("Crachá recusado: "+caso.motivo, "")
		})
	}
	confereCodigo(t, c.manda(http.MethodPost, "/mcp", map[string]string{"Authorization": "Basic YTph"}, strings.NewReader(consulta)), 401)
	if n := c.central.mcp.Load(); n != 0 {
		t.Fatalf("%d chamadas chegaram à central", n)
	}
	confereCodigo(t, c.usa(bom, consulta), 200)
	confereCodigo(t, c.usa(k.cracha(t, "ana", map[string]any{"aud": []string{"x", "http://entrada.exemplo/mcp"}}), consulta), 200)
}

func TestOCrachaDoPainelNaoServeAqui(t *testing.T) {
	c := novaCena(t)
	for _, muda := range []map[string]any{{"azp": "painel", "aud": "central-painel"}, {"azp": "painel"}, {"aud": c.central.URL + "/api"}} {
		confereCodigo(t, c.usa(c.keycloak.cracha(t, "elisa", muda), consulta), 403)
		ia, _ := muda["azp"].(string)
		if ia == "" {
			ia = "claude-code"
		}
		c.umaRecusa("Crachá de "+ia+" usado no lugar errado", "elisa")
	}
	if n := c.central.mcp.Load(); n != 0 {
		t.Fatalf("%d chamadas chegaram à central", n)
	}
}

func TestPassaOConteudoSemMudarEComAProva(t *testing.T) {
	c := novaCena(t)
	cracha := c.keycloak.cracha(t, "bruno", nil)
	corpo := "{ \"jsonrpc\":\"2.0\",\"id\":1, \"method\":\"ping\",\"valor\":200.010 }\n"
	r := c.manda(http.MethodPost, "/mcp", map[string]string{"Authorization": "bearer " + cracha, "Content-Type": "application/json", "Accept": "application/json, text/event-stream",
		"Mcp-Protocol-Version": "2025-11-25", "X-Prova": "inventada", "X-Forwarded-For": "1.2.3.4", "Cookie": "a=b"}, strings.NewReader(corpo))
	confereCodigo(t, r, 200)

	recebido := c.central.ultimo.Header
	if c.central.corpo != corpo {
		t.Fatalf("o corpo mudou: %q", c.central.corpo)
	}
	if recebido.Get("Authorization") != "Bearer "+cracha || recebido.Get("Mcp-Protocol-Version") != "2025-11-25" || recebido.Get("Accept") != "application/json, text/event-stream" {
		t.Fatalf("faltou cabeçalho: %v", recebido)
	}
	if recebido.Get("X-Forwarded-For") != "" || recebido.Get("Cookie") != "" || len(recebido.Values("X-Prova")) != 1 {
		t.Fatalf("passou cabeçalho a mais: %v", recebido)
	}
	conferePelaChavePublica(t, c, recebido.Get("X-Prova"))
}

// le abre um pedaço de JWT.
func le(t *testing.T, pedaco string, destino any) {
	t.Helper()
	b, err := base64.RawURLEncoding.DecodeString(pedaco)
	if err == nil {
		err = json.Unmarshal(b, destino)
	}
	if err != nil {
		t.Fatal(err)
	}
}

func conferePelaChavePublica(t *testing.T, c *cena, prova string) {
	t.Helper()
	var lidas struct {
		Chaves []struct{ Kid, X, Y string } `json:"keys"`
	}
	if err := json.Unmarshal([]byte(c.manda(http.MethodGet, "/interno/chaves", nil, nil).corpo), &lidas); err != nil {
		t.Fatal(err)
	}
	chave, pedacos := lidas.Chaves[0], strings.Split(prova, ".")
	confereAssinatura(t, chave.X, chave.Y, pedacos)

	var topo, dados map[string]any
	le(t, pedacos[0], &topo)
	le(t, pedacos[1], &dados)
	if topo["alg"] != "ES256" || topo["kid"] != chave.Kid || dados["iss"] != "entrada" || dados["aud"] != "central" {
		t.Fatalf("prova inesperada: %v %v", topo, dados)
	}
	vence, _ := dados["exp"].(float64)
	if falta := time.Until(time.Unix(int64(vence), 0)); falta <= 25*time.Second || falta > 30*time.Second {
		t.Fatalf("a prova vale por %s", falta)
	}
}

func confereAssinatura(t *testing.T, x, y string, pedacos []string) {
	t.Helper()
	bx, _ := base64.RawURLEncoding.DecodeString(x)
	by, _ := base64.RawURLEncoding.DecodeString(y)
	publica, err := ecdsa.ParseUncompressedPublicKey(elliptic.P256(), append(append([]byte{4}, bx...), by...))
	if err != nil {
		t.Fatal(err)
	}
	assinatura, _ := base64.RawURLEncoding.DecodeString(pedacos[2])
	resumo := sha256.Sum256([]byte(pedacos[0] + "." + pedacos[1]))
	if len(assinatura) != 64 || !ecdsa.Verify(publica, resumo[:], new(big.Int).SetBytes(assinatura[:32]), new(big.Int).SetBytes(assinatura[32:])) {
		t.Fatal("a chave pública não confere a prova")
	}
}

func TestARespostaEADaCentralSemMostrarEnderecoDeDentro(t *testing.T) {
	c := novaCena(t)
	c.central.atende = func(w http.ResponseWriter, _ *http.Request) {
		w.Header().Set("Content-Type", "application/problem+json")
		w.Header().Set("Location", c.central.URL+"/outro")
		w.Header().Set("Server", "central:8080")
		w.Header().Set("X-Interno", c.central.URL)
		w.WriteHeader(http.StatusBadRequest)
		_, _ = io.WriteString(w, `{"detail":"o campo pedido só tem algarismos"}`)
	}
	r := c.usa(c.keycloak.cracha(t, "bruno", nil), consulta)
	confereCodigo(t, r, 400)
	if r.corpo != `{"detail":"o campo pedido só tem algarismos"}` || r.cabecalhos.Get("Content-Type") != "application/problem+json" {
		t.Fatalf("a resposta mudou: %+v", r)
	}
	for nome := range r.cabecalhos {
		if nome != "Content-Type" && nome != "Content-Length" && nome != "Date" {
			t.Fatalf("cabeçalho a mais: %s", nome)
		}
	}
}

func TestA61aChamadaDoMinutoEsperaEContaPorPessoaEPorIA(t *testing.T) {
	c := novaCena(t)
	ana := c.keycloak.cracha(t, "ana", nil)
	for range 60 {
		confereCodigo(t, c.usa(ana, consulta), 200)
	}
	r := c.usa(ana, consulta)
	confereCodigo(t, r, 429)
	if espera, err := strconv.Atoi(r.cabecalhos.Get("Retry-After")); err != nil || espera < 1 || espera > 60 {
		t.Fatalf("espera inesperada: %s", r.cabecalhos.Get("Retry-After"))
	}
	if n := c.central.mcp.Load(); n != 60 {
		t.Fatalf("chegaram %d à central", n)
	}
	c.umaRecusa("Chamadas demais em um minuto", "ana")

	confereCodigo(t, c.usa(c.keycloak.cracha(t, "ana", map[string]any{"azp": "codex"}), consulta), 200)
	confereCodigo(t, c.usa(c.keycloak.cracha(t, "bruno", nil), consulta), 200)
	// Entrar e listar têm a sua conta. O que não dá para ler, ou tenta passar por outra coisa, conta como ferramenta.
	confereCodigo(t, c.usa(ana, `{"jsonrpc":"2.0","id":1,"method":"tools/list"}`), 200)
	for _, disfarce := range []string{"{invalido", `[]`, `{"method":"tools/call","METHOD":"ping"}`, `{"method":"ping","method":"tools\/call"}`, `{"method":"ping"} x`, `{"id":1}`} {
		confereCodigo(t, c.usa(ana, disfarce), 429)
	}
}

func TestOLimiteVemDaCentral(t *testing.T) {
	c := novaCena(t)
	c.entrada.limite.Guarda(2)
	ana := c.keycloak.cracha(t, "ana", nil)
	confereCodigo(t, c.usa(ana, consulta), 200)
	confereCodigo(t, c.usa(ana, consulta), 200)
	confereCodigo(t, c.usa(ana, consulta), 429)
}

func TestSemNuncaTerPerguntadoOLimiteNinguemPassa(t *testing.T) {
	t.Parallel()
	c := novaCena(t)
	c.entrada.limite.Guarda(0)
	c.central.limite.Store(0)
	c.entrada.rotinas(t.Context())
	ana := c.keycloak.cracha(t, "ana", nil)
	r := c.usa(ana, consulta)
	confereCodigo(t, r, 503)
	if !strings.Contains(r.corpo, "Tente de novo") {
		t.Fatalf("veio %s", r.corpo)
	}
	confereCodigo(t, c.usa("qualquer.coisa.x", consulta), 401)
	if n := c.central.mcp.Load(); n != 0 {
		t.Fatalf("%d chamadas chegaram à central", n)
	}

	// A central volta, e a entrada fica sabendo sozinha. Depois, guarda a resposta mesmo se ela parar.
	c.central.limite.Store(60)
	for limite := time.Now().Add(5 * time.Second); c.usa(ana, consulta).codigo != 200; time.Sleep(50 * time.Millisecond) {
		if time.Now().After(limite) {
			t.Fatal("a entrada não perguntou de novo")
		}
	}
}

func TestCentralParadaLentaOuQueNaoAReconheceVira503(t *testing.T) {
	t.Parallel()
	c := novaCena(t)
	ana := c.keycloak.cracha(t, "ana", nil)
	c.central.atende = func(w http.ResponseWriter, _ *http.Request) {
		w.Header().Set("X-Prova", "recusada")
		w.WriteHeader(http.StatusForbidden)
	}
	confereCodigo(t, c.usa(ana, consulta), 503)

	c.central.muda.Store(true)
	inicio := time.Now()
	r := c.usa(ana, consulta)
	confereCodigo(t, r, 503)
	if demora := time.Since(inicio); demora < 4400*time.Millisecond || demora > 5*time.Second {
		t.Fatalf("respondeu em %s", demora)
	}
	if !strings.Contains(r.corpo, "Tente de novo") || strings.Contains(r.corpo, "127.0.0.1") {
		t.Fatalf("veio %s", r.corpo)
	}

	c.central.CloseClientConnections()
	c.central.Close()
	confereCodigo(t, c.usa(ana, consulta), 503)
	confereCodigo(t, c.usa("a.b.c", consulta), 401)
}

func TestCorpoGrandeRotaErradaEMetodoErrado(t *testing.T) {
	c := novaCena(t)
	ana := c.keycloak.cracha(t, "ana", nil)
	limite := strings.Repeat(" ", 64<<10)
	confereCodigo(t, c.usa(ana, limite+" "), 413)
	confereCodigo(t, c.usa(ana, limite), 200)
	// Sem dizer o tamanho, e sem crachá: o tamanho vem antes.
	confereCodigo(t, c.manda(http.MethodPost, "/mcp", nil, io.MultiReader(strings.NewReader(limite), strings.NewReader("x"))), 413)
	confereCodigo(t, c.manda(http.MethodGet, "/mcp", nil, nil), 405)
	confereCodigo(t, c.manda(http.MethodGet, "/nao-existe", nil, nil), 404)
	confereCodigo(t, c.manda(http.MethodGet, "/interno/regras", nil, nil), 404)
}

func TestAsRepetidasVaoSomadasEOEnvioPerdidoVaiDeNovoComOMesmoID(t *testing.T) {
	c := novaCena(t)
	for i := range 10_000 {
		c.entrada.recusas.Conta("Crachá recusado: vencido", "203.0.113.7", quemNinguem)
		if i%1000 == 0 {
			confereCodigo(t, c.usa("a.b.c", consulta), 401)
		}
	}
	c.central.perde.Store(true)
	c.mandaRecusas()
	confereCodigo(t, c.usa("a.b.c", consulta), 401) // esta fica para o envio seguinte
	c.central.perde.Store(false)
	c.mandaRecusas()
	c.mandaRecusas()
	c.mandaRecusas()

	envios := c.central.recebidos()
	if len(envios) != 3 || envios[0].ID != envios[1].ID || envios[1].ID == envios[2].ID {
		t.Fatalf("envios inesperados: %+v", envios)
	}
	total := porOrigem(t, envios[1:])
	if total["203.0.113.7"] != 10_000 || total["127.0.0.1"] != 11 {
		t.Fatalf("a soma não bate: %v", total)
	}
}

func porOrigem(t *testing.T, envios []envio) map[string]int {
	t.Helper()
	total := map[string]int{}
	for _, e := range envios {
		for _, r := range e.Recusas {
			total[r.Origem] += r.Quantidade
			if r.Minuto.Second() != 0 || time.Since(r.Minuto) > 2*time.Minute {
				t.Fatalf("minuto inesperado: %s", r.Minuto)
			}
		}
	}
	return total
}

func TestComACentralParadaAContagemEsperaPorEla(t *testing.T) {
	c := novaCena(t)
	c.central.perde.Store(true)
	for range 3 {
		confereCodigo(t, c.manda(http.MethodPost, "/mcp", nil, strings.NewReader(consulta)), 401)
		c.mandaRecusas()
	}
	c.central.perde.Store(false)
	antes := len(c.central.recebidos())
	c.mandaRecusas()
	c.mandaRecusas()
	if total := porOrigem(t, c.central.recebidos()[antes:]); total["127.0.0.1"] != 3 {
		t.Fatalf("chegaram %v", total)
	}
}

func TestKeycloakParado(t *testing.T) {
	t.Parallel()
	c := novaCena(t)
	c.keycloak.modo.Store(1)
	ana := c.keycloak.cracha(t, "ana", nil)
	r := c.usa(ana, consulta)
	confereCodigo(t, r, 503)
	if !strings.Contains(r.corpo, "Login fora do ar") {
		t.Fatalf("veio %s", r.corpo)
	}
	c.keycloak.modo.Store(0)
	time.Sleep(1100 * time.Millisecond)
	confereCodigo(t, c.usa(ana, consulta), 200)

	// Quem já entrou continua, e crachás inventados não prendem ninguém nem viram uma pergunta cada um.
	c.keycloak.modo.Store(2)
	antes := c.keycloak.buscas.Load()
	inicio := time.Now()
	for i := range 20 {
		topo := map[string]any{"alg": "RS256", "kid": "inventada-" + strconv.Itoa(i)}
		confereCodigo(t, c.usa(assina(t, c.keycloak.chave, topo, c.keycloak.certo("ana")), consulta), 401)
	}
	confereCodigo(t, c.usa(ana, consulta), 200)
	if buscas := c.keycloak.buscas.Load() - antes; buscas > 2 || time.Since(inicio) > 5*time.Second {
		t.Fatalf("%d perguntas em %s", buscas, time.Since(inicio))
	}
}

func TestChaveTrocadaNoKeycloakValeNaPrimeiraChamada(t *testing.T) {
	c := novaCena(t)
	confereCodigo(t, c.usa(c.keycloak.cracha(t, "ana", nil), consulta), 200)
	c.keycloak.nome.Store("nova")
	confereCodigo(t, c.usa(c.keycloak.cracha(t, "ana", nil), consulta), 200)
}

// Sem chave nenhuma, uma pergunta por crachá faria a fila esperar 2 segundos cada um.
func TestAFilaNaoEsperaPeloKeycloakTravado(t *testing.T) {
	t.Parallel()
	c := novaCena(t)
	c.keycloak.modo.Store(2)
	ana := c.keycloak.cracha(t, "ana", nil)
	inicio := time.Now()
	var fila sync.WaitGroup
	for range 20 {
		fila.Go(func() {
			if r := c.usa(ana, consulta); r.codigo != 503 {
				t.Errorf("veio %d", r.codigo)
			}
		})
	}
	fila.Wait()
	if demora := time.Since(inicio); demora > 5*time.Second {
		t.Fatalf("a fila esperou %s", demora)
	}
}

// No Docker Compose, o navegador e a entrada acham o Keycloak por endereços diferentes, e o crachá traz o do navegador.
func TestAchaOKeycloakPorDentroEContinuaExigindoOEmissorDeFora(t *testing.T) {
	k := novoKeycloak(t)
	k.emissor = "http://login.exemplo/realms/loja"
	c := novaCenaCom(t, k)

	confereCodigo(t, c.usa(k.cracha(t, "ana", nil), consulta), 200)
	confereCodigo(t, c.usa(k.cracha(t, "ana", map[string]any{"iss": k.URL}), consulta), 401)
	if r := c.manda(http.MethodGet, "/.well-known/oauth-protected-resource", nil, nil); !strings.Contains(r.corpo, `["http://login.exemplo/realms/loja"]`) || strings.Contains(r.corpo, k.URL) {
		t.Fatalf("a IA tem de ver só o endereço de fora: %s", r.corpo)
	}
}
