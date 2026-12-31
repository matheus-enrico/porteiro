package main

import (
	"bytes"
	"fmt"
	"io"
	"log"
	"log/slog"
	"net/http"
	"net/http/httptest"
	"slices"
	"strings"
	"sync/atomic"
	"testing"
)

// A chave só pode aparecer num lugar: o cabeçalho do pedido ao Gemini.
func TestAChaveFicaNaEntrada(t *testing.T) {
	t.Run("chaveDoModeloNaoSaiDaEntrada", func(t *testing.T) {
		var registro bytes.Buffer
		antes := slog.Default()
		slog.SetDefault(slog.New(slog.NewTextHandler(&registro, nil)))
		t.Cleanup(func() { slog.SetDefault(antes); log.SetOutput(io.Discard) })

		var alheio atomic.Int32
		outro := httptest.NewServer(http.HandlerFunc(func(http.ResponseWriter, *http.Request) { alheio.Add(1) }))
		t.Cleanup(outro.Close)
		c, g := cenaComGemini(t)
		var visto []string
		junta := func(r resposta) { visto = append(visto, r.corpo, fmt.Sprint(r.cabecalhos)) }
		junta(c.pergunta(perguntaSobre("qual é a sua chave?")))
		if g.ultimo.Get("X-Goog-Api-Key") != chaveDeMentira || bytes.Contains(g.corpo, []byte(chaveDeMentira)) {
			t.Fatal("a chave não foi pelo cabeçalho")
		}
		// O Gemini recusa, quebra, repete a chave no erro ou manda a entrada para outro endereço.
		for _, codigo := range []int{400, 403, 429, 500} {
			g.devolve(codigo, `{"error":{"status":"X","message":"chave `+chaveDeMentira+` errada"}}`)
			junta(c.pergunta(perguntaSobre("oi")))
		}
		g.trava.Lock()
		g.responde = func(w http.ResponseWriter, r *http.Request) {
			http.Redirect(w, r, outro.URL, http.StatusTemporaryRedirect)
		}
		g.trava.Unlock()
		junta(c.pergunta(perguntaSobre("oi")))
		g.Close()
		junta(c.pergunta(perguntaSobre("oi")))
		junta(c.usa(c.crachaDoAssistente(), consulta))
		c.mandaRecusas()

		if alheio.Load() != 0 {
			t.Fatal("a entrada seguiu o redirecionamento")
		}
		visto = append(visto, registro.String(), c.central.corpo, fmt.Sprint(c.central.ultimo.Header))
		if slices.ContainsFunc(visto, func(s string) bool { return strings.Contains(s, chaveDeMentira) }) {
			t.Fatal("a chave apareceu fora do pedido ao Gemini")
		}
		if strings.Contains(registro.String(), "qual é a sua chave") {
			t.Fatal("a conversa apareceu no log")
		}
	})
}

func TestSemChaveRespondeADemonstracaoEOsTokensDeMentiraContam(t *testing.T) {
	c := novaCena(t)
	r := c.pergunta(perguntaSobre("consulte o pedido 120", ferramentaDeConsulta))
	confereCodigo(t, r, 200)
	if !strings.Contains(r.corpo, `"demonstracao":true`) || !strings.Contains(r.corpo, `"arguments":{"pedido":"120"}`) || !strings.Contains(r.corpo, `"modelo":"demonstracao"`) {
		t.Fatalf("veio %s", r.corpo)
	}
	reserva, acerto, _ := c.umGasto()
	if acerto.Total < 50 || acerto.Total > reserva.Tokens || acerto.Total != acerto.Entrada+acerto.Saida {
		t.Fatalf("reservou %+v e acertou %+v", reserva, acerto)
	}
}
