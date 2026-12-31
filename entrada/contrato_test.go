package main

import (
	"crypto/sha256"
	"encoding/base64"
	"encoding/json"
	"fmt"
	"html"
	"io"
	"net/http"
	"net/url"
	"os"
	"regexp"
	"strconv"
	"strings"
	"testing"
	"time"

	"app/internal/dados"
	"app/internal/negocio"
)

// A central de verdade só atende a entrada que está no ar: a assinatura deste teste ela não conhece, e tem de recusar. O que ela
// responde à prova certa se vê por aquela entrada.
func TestContratoACentralRecusaQuemNaoEAEntrada(t *testing.T) {
	assinatura, err := negocio.NovaAssinatura()
	if err != nil {
		t.Fatal(err)
	}
	central := dados.NovaCentral(os.Getenv("URL_CENTRAL"), assinatura)
	_, errRegras := central.Regras(t.Context())
	errManda := central.Manda(t.Context(), negocio.Envio{ID: "6d6b7a52-58c7-4c57-9c0f-3b8f4f1f6a11"})
	_, errRepassa := central.Repassa(t.Context(), "a.b.c", negocio.Mensagem{Corpo: []byte("{}")})
	errReserva := central.Reserva(t.Context(), "a.b.c", negocio.Gasto{ID: "6d6b7a52-58c7-4c57-9c0f-3b8f4f1f6a12", Modelo: "x", Tokens: 1})
	errAcerta := central.Acerta(t.Context(), "6d6b7a52-58c7-4c57-9c0f-3b8f4f1f6a12", negocio.Uso{})
	for _, err := range []error{errRegras, errManda, errRepassa, errReserva, errAcerta} {
		if err == nil || !strings.Contains(err.Error(), "não reconheceu a prova") {
			t.Fatalf("veio %v", err)
		}
	}
}

func TestContratoACentralAtendeAEntradaEGuardaAsRecusas(t *testing.T) {
	entrada, central := nestaMaquina(t, "URL_ENTRADA"), nestaMaquina(t, "URL_CENTRAL")
	emissor := ondeEntrar(t, entrada)
	ana := entra(t, emissor, "ana", "claude-code", "http://localhost:45454/callback")
	carla := entra(t, emissor, "carla", "painel", nestaMaquina(t, "URL_PAINEL")+"/entrar/volta")

	// Só passa quem já soube o limite pela central, e com a prova que ela aceitou.
	codigo, corpo := pede(t, http.MethodPost, entrada+"/mcp", ana, consulta)
	if codigo != 200 || !strings.Contains(corpo, "480.00") {
		t.Fatalf("a consulta deu %d: %s", codigo, corpo)
	}
	inicio := time.Now()
	if codigo, _ := pede(t, http.MethodPost, entrada+"/mcp", "a.b.c", consulta); codigo != 401 {
		t.Fatalf("o crachá falso deu %d", codigo)
	}
	for !strings.Contains(historico(t, central, carla), "Crachá recusado: assinatura ou formato inválido, vindo de ") {
		if time.Since(inicio) > 5*time.Second {
			t.Fatal("a recusa não chegou ao histórico em 5 segundos")
		}
		time.Sleep(100 * time.Millisecond)
	}
}

func TestContratoAsChavesDoAssistenteSeLeem(t *testing.T) {
	chaves, err := dados.NovoAssistente(os.Getenv("URL_ASSISTENTE")).Busca(t.Context())
	if err != nil || len(chaves) != 1 {
		t.Fatalf("vieram %d chaves, %v", len(chaves), err)
	}
}

// nestaMaquina só tira a porta do ambiente: este teste nunca fala com outro computador.
func nestaMaquina(t *testing.T, nome string) string {
	t.Helper()
	endereco, err := url.Parse(os.Getenv(nome))
	if err != nil {
		t.Fatal(err)
	}
	porta, err := strconv.Atoi(endereco.Port())
	if err != nil {
		t.Fatalf("%s não tem porta: %v", nome, err)
	}
	return fmt.Sprintf("http://localhost:%d", porta)
}

// ondeEntrar descobre o login como uma IA: pela entrada.
func ondeEntrar(t *testing.T, entrada string) string {
	t.Helper()
	var lido struct {
		Entradas []string `json:"authorization_servers"`
	}
	r := vai(t, http.MethodGet, entrada+"/.well-known/oauth-protected-resource", nil, "")
	if err := json.Unmarshal([]byte(r.corpo), &lido); err != nil || len(lido.Entradas) != 1 {
		t.Fatalf("a entrada não disse onde entrar: %d %s", r.codigo, r.corpo)
	}
	return lido.Entradas[0]
}

func historico(t *testing.T, central, cracha string) string {
	t.Helper()
	codigo, corpo := pede(t, http.MethodGet, central+"/api/historico", cracha, "")
	if codigo != 200 {
		t.Fatalf("o histórico deu %d: %s", codigo, corpo)
	}
	return corpo
}

func pede(t *testing.T, metodo, endereco, cracha, corpo string) (int, string) {
	t.Helper()
	r := vai(t, metodo, endereco, map[string]string{"Authorization": "Bearer " + cracha, "Content-Type": "application/json", "Accept": "application/json, text/event-stream"}, corpo)
	return r.codigo, r.corpo
}

func vai(t *testing.T, metodo, endereco string, cabecalhos map[string]string, corpo string) resposta {
	t.Helper()
	pedido, err := http.NewRequestWithContext(t.Context(), metodo, endereco, strings.NewReader(corpo))
	if err != nil {
		t.Fatal(err)
	}
	for nome, valor := range cabecalhos {
		pedido.Header.Set(nome, valor)
	}
	rede := &http.Client{Timeout: 20 * time.Second, CheckRedirect: func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse }}
	r, err := rede.Do(pedido)
	if err != nil {
		t.Fatal(err)
	}
	defer func() { _ = r.Body.Close() }()
	lido, err := io.ReadAll(r.Body)
	if err != nil {
		t.Fatal(err)
	}
	return resposta{r.StatusCode, r.Header, string(lido)}
}

// entra passa pela tela do Keycloak, com PKCE, como o Claude Code faz. Nenhum cliente aceita senha direto.
func entra(t *testing.T, emissor, pessoa, cliente, volta string) string {
	t.Helper()
	base := emissor + "/protocol/openid-connect"
	segredo := strings.Repeat("prova-de-teste-", 4)
	resumo := sha256.Sum256([]byte(segredo))
	tela := vai(t, http.MethodGet, base+"/auth?"+url.Values{"client_id": {cliente}, "response_type": {"code"}, "scope": {"openid"}, "redirect_uri": {volta},
		"code_challenge": {base64.RawURLEncoding.EncodeToString(resumo[:])}, "code_challenge_method": {"S256"}}.Encode(), nil, "")
	var cookies []string
	for _, c := range tela.cabecalhos.Values("Set-Cookie") {
		cookies = append(cookies, strings.Split(c, ";")[0])
	}
	formulario := regexp.MustCompile(`action="([^"]+)"`).FindStringSubmatch(tela.corpo)
	if formulario == nil {
		t.Fatalf("a tela de login deu %d", tela.codigo)
	}
	tipo := "application/x-www-form-urlencoded"
	dentro := vai(t, http.MethodPost, html.UnescapeString(formulario[1]), map[string]string{"Content-Type": tipo, "Cookie": strings.Join(cookies, "; ")},
		url.Values{"username": {pessoa}, "password": {pessoa}}.Encode())
	destino, err := url.Parse(dentro.cabecalhos.Get("Location"))
	if err != nil {
		t.Fatal(err)
	}
	troca := vai(t, http.MethodPost, base+"/token", map[string]string{"Content-Type": tipo}, url.Values{"grant_type": {"authorization_code"}, "client_id": {cliente},
		"code": {destino.Query().Get("code")}, "redirect_uri": {volta}, "code_verifier": {segredo}}.Encode())
	var lida struct {
		Cracha string `json:"access_token"`
	}
	if err := json.Unmarshal([]byte(troca.corpo), &lida); err != nil || lida.Cracha == "" {
		t.Fatalf("o login de %s deu %d", pessoa, troca.codigo)
	}
	return lida.Cracha
}
