package main

import (
	"bytes"
	"encoding/json"
	"io"
	"net/http"
	"strings"
	"sync"
	"sync/atomic"
	"testing"
	"time"
)

func leJSON(t *testing.T, texto []byte, destino any) {
	t.Helper()
	if err := json.Unmarshal(texto, destino); err != nil {
		t.Fatalf("%v em %s", err, texto)
	}
}

func motivoDa(t *testing.T, r resposta) string {
	t.Helper()
	var lido struct {
		Motivo string `json:"motivo"`
	}
	leJSON(t, []byte(r.corpo), &lido)
	return lido.Motivo
}

// umGasto exige uma reserva só e devolve com quanto ela foi acertada. Falso: continua reservada.
func (c *cena) umGasto() (reservado, acertado, bool) {
	c.t.Helper()
	reservas, acertos := c.central.cofre.como()
	if len(reservas) != 1 {
		c.t.Fatalf("esperava uma reserva, veio %+v", reservas)
	}
	acerto, sim := acertos[reservas[0].ID]
	return reservas[0], acerto, sim
}

func TestReservaOMaximoPerguntaEAcertaComOGastoReal(t *testing.T) {
	c, _ := cenaComGemini(t)
	corpo := perguntaSobre("qual a situação do 120?", ferramentaDeConsulta)
	r := c.pergunta(corpo)
	confereCodigo(t, r, 200)

	reserva, acerto, _ := c.umGasto()
	if reserva.Tokens != len(corpo)+1000+2048 || reserva.Modelo != "gemini-3.5-flash-lite" || !strings.Contains(reserva.cracha, ".") {
		t.Fatalf("reservou %+v", reserva)
	}
	if acerto != (acertado{905, 65, 970}) {
		t.Fatalf("acertou %+v", acerto)
	}
	var lida struct {
		Situacao     string            `json:"situacao"`
		Passos       []json.RawMessage `json:"passos"`
		Modelo       string            `json:"modelo"`
		Demonstracao bool              `json:"demonstracao"`
	}
	leJSON(t, []byte(r.corpo), &lida)
	if lida.Situacao != "requires_action" || len(lida.Passos) != 2 || string(lida.Passos[0]) != `{"type":"thought","signature":"Ab+/=="}` || lida.Demonstracao {
		t.Fatalf("veio %s", r.corpo)
	}
}

func TestOQueVaiAoGemini(t *testing.T) {
	c, g := cenaComGemini(t)
	confereCodigo(t, c.pergunta(perguntaSobre("qual a situação do 120?", ferramentaDeConsulta)), 200)
	var mandado map[string]any
	leJSON(t, g.corpo, &mandado)
	if mandado["model"] != "gemini-3.5-flash-lite" || mandado["store"] != false || mandado["system_instruction"] != "Você é o assistente." {
		t.Fatalf("mandou %s", g.corpo)
	}
	config, _ := json.Marshal(mandado["generation_config"])
	if string(config) != `{"max_output_tokens":2048,"thinking_level":"minimal"}` || g.ultimo.Get("Api-Revision") != "2026-05-20" {
		t.Fatalf("mandou %s", config)
	}
	if !bytes.Contains(g.corpo, []byte(`"tools":[`+ferramentaDeConsulta+`]`)) {
		t.Fatalf("a ferramenta mudou: %s", g.corpo)
	}
}

func TestQuemNaoEOAssistenteNaoUsaOModelo(t *testing.T) {
	c, g := cenaComGemini(t)
	bom, certo, corpo := c.crachaDoAssistente(), map[string]any{"alg": "ES384", "kid": "dele"}, perguntaSobre("oi")
	provas := map[string]string{
		"sem prova":          "",
		"o crachá":           bom,
		"vencida":            c.provas.prova(map[string]any{"exp": time.Now().Add(-time.Second).Unix()}),
		"longa demais":       c.provas.prova(map[string]any{"exp": time.Now().Add(time.Hour).Unix()}),
		"para outro":         c.provas.prova(map[string]any{"aud": "central"}),
		"de outro programa":  c.provas.prova(map[string]any{"iss": "entrada"}),
		"de outra chave":     c.provas.provaCom(novaChaveES384(t), certo, nil),
		"sem assinatura":     b64([]byte(`{"alg":"none"}`)) + "." + b64([]byte(`{"iss":"assistente","aud":"entrada"}`)) + ".",
		"de outro algoritmo": c.provas.provaCom(c.provas.chave, map[string]any{"alg": "ES256", "kid": "dele"}, nil),
		"de chave inventada": c.provas.provaCom(c.provas.chave, map[string]any{"alg": "ES384", "kid": "outra"}, nil),
	}
	for nome, prova := range provas {
		t.Run(nome, func(t *testing.T) {
			r := c.perguntaCom(prova, bom, corpo)
			confereCodigo(t, r, 403)
			if r.cabecalhos.Get("X-Prova") != "recusada" {
				t.Fatal("o assistente não sabe que o recusado foi ele")
			}
			c.umaRecusa("Uso do modelo sem a prova do assistente", "")
		})
	}
	crachas := map[string]struct {
		cracha string
		codigo int
	}{
		"do painel":      {c.keycloak.cracha(t, "bruno", map[string]any{"azp": "painel", "aud": "central-painel"}), 403},
		"de outra IA":    {c.keycloak.cracha(t, "bruno", nil), 403},
		"vencido":        {c.keycloak.cracha(t, "bruno", map[string]any{"azp": "assistente", "exp": 1}), 401},
		"nenhum crachá":  {"", 401},
		"qualquer coisa": {"a.b.c", 401},
	}
	for nome, caso := range crachas {
		t.Run(nome, func(t *testing.T) {
			confereCodigo(t, c.perguntaCom(c.provas.prova(nil), caso.cracha, corpo), caso.codigo)
		})
	}
	if reservas, _ := c.central.cofre.como(); len(reservas) != 0 || g.pedidos.Load() != 0 {
		t.Fatalf("gastou: %d reservas e %d perguntas", len(reservas), g.pedidos.Load())
	}
	if n := c.provas.buscas.Load(); n > 2 {
		t.Fatalf("as provas inventadas viraram %d buscas de chave", n)
	}
	confereCodigo(t, c.pergunta(corpo), 200)
}

func TestOAssistenteNaoMandaNoQueEDaEntrada(t *testing.T) {
	c, g := cenaComGemini(t)
	base := strings.TrimSuffix(perguntaSobre("oi"), "}")
	for nome, corpo := range map[string]string{
		"outro modelo":          base + `,"model":"gemini-pro"}`,
		"resposta maior":        base + `,"generation_config":{"thinking_level":"high"}}`,
		"guardar":               base + `,"store":true}`,
		"continuar outra":       base + `,"previous_interaction_id":"x"}`,
		"duas perguntas":        base + `}{}`,
		"etapa desconhecida":    `{"instrucoes":"x","conversa":[{"type":"system","content":[]}],"ferramentas":[]}`,
		"imagem":                `{"instrucoes":"x","conversa":[{"type":"user_input","content":[{"type":"image","uri":"https://x.example"}]}],"ferramentas":[]}`,
		"busca na internet":     perguntaSobre("oi", `{"type":"google_search"}`),
		"ferramenta com a mais": perguntaSobre("oi", `{"type":"function","name":"x","description":"","parameters":{},"url":"https://x.example"}`),
		"ferramenta sem nada":   perguntaSobre("oi", `{"type":"function","name":"x","description":""}`),
		"conversa vazia":        `{"instrucoes":"x","conversa":[],"ferramentas":[]}`,
		"nulo":                  `null`,
		"etapa nula":            `{"instrucoes":"x","conversa":[null],"ferramentas":[]}`,
		"cortado":               base,
		"vazio":                 ``,
	} {
		t.Run(nome, func(t *testing.T) { confereCodigo(t, c.pergunta(corpo), 400) })
	}
	confereCodigo(t, c.pergunta(perguntaSobre(strings.Repeat("a", 16<<10))), 413)
	if reservas, _ := c.central.cofre.como(); len(reservas) != 0 || g.pedidos.Load() != 0 {
		t.Fatal("o que foi recusado gastou")
	}
}

func TestSemReservaOModeloNaoEChamado(t *testing.T) {
	c, g := cenaComGemini(t)
	nega := func(codigo int, corpo string) func(http.ResponseWriter) {
		return func(w http.ResponseWriter) { w.WriteHeader(codigo); _, _ = io.WriteString(w, corpo) }
	}
	casos := []struct {
		nome, corpo, motivo, recusa string
		deLa, codigo                int
	}{
		{"teto", `{"motivo":"teto_do_dia","detail":"O limite de tokens de hoje acabou.","volta_em":"2027-01-01T00:00:00Z"}`, "teto_do_dia", "Limite de tokens do dia atingido", 429, 429},
		{"pessoa", `{"motivo":"pessoa_bloqueada","detail":"Você está bloqueado."}`, "pessoa_bloqueada", "Uso do modelo negado: Você está bloqueado.", 403, 403},
		{"ia", `{"motivo":"ia_bloqueada","detail":"A IA está bloqueada."}`, "ia_bloqueada", "Uso do modelo negado: A IA está bloqueada.", 403, 403},
		{"fora do ar", `{}`, "central_sem_resposta", "", 503, 503},
	}
	for _, caso := range casos {
		t.Run(caso.nome, func(t *testing.T) {
			c.central.cofre.muda(func(f *cofre) { f.recusa = nega(caso.deLa, caso.corpo) })
			r := c.pergunta(perguntaSobre("oi"))
			confereCodigo(t, r, caso.codigo)
			if motivoDa(t, r) != caso.motivo || strings.Contains(r.corpo, "volta_em") != (caso.nome == "teto") {
				t.Fatalf("veio %s", r.corpo)
			}
			if caso.recusa != "" {
				c.umaRecusa(caso.recusa, "bruno")
			}
		})
	}
	c.central.muda.Store(true)
	inicio := time.Now()
	confereCodigo(t, c.pergunta(perguntaSobre("oi")), 503)
	if time.Since(inicio) > 5*time.Second || g.pedidos.Load() != 0 {
		t.Fatalf("levou %v, com %d perguntas ao modelo", time.Since(inicio), g.pedidos.Load())
	}
}

func TestAReservaCujaRespostaSePerdeuVoltaDepois(t *testing.T) {
	c, g := cenaComGemini(t)
	c.central.cofre.muda(func(f *cofre) { f.perde = true })
	confereCodigo(t, c.pergunta(perguntaSobre("oi")), 503)
	c.entrada.modelo.MandaAcertos(t.Context())
	if _, acerto, sim := c.umGasto(); !sim || acerto != (acertado{}) || g.pedidos.Load() != 0 {
		t.Fatalf("a reserva não voltou: %+v", acerto)
	}
}

func TestOQueAconteceComAReservaQuandoOModeloFalha(t *testing.T) {
	semUso := `{"status":"completed","steps":[]}`
	for nome, caso := range map[string]struct {
		corpo, motivo string
		dele, codigo  int
		volta         bool
	}{
		"ocupado":            {`{"error":{"status":"RESOURCE_EXHAUSTED"}}`, "modelo_ocupado", 429, 503, true},
		"sobrecarregado":     {`{"error":{"code":503,"message":"The model is overloaded.","status":"UNAVAILABLE"}}`, "modelo_ocupado", 503, 503, true},
		"503 de outro":       {`<html>`, "modelo_sem_resposta", 503, 503, false},
		"pergunta errada":    {`{"error":{"message":"segredo da conversa"}}`, "modelo_recusou", 400, 502, true},
		"chave que não vale": {`{}`, "modelo_recusou", 403, 502, true},
		"quebrou":            {`{}`, "modelo_sem_resposta", 500, 503, false},
		"não diz o gasto":    {semUso, "modelo_sem_resposta", 200, 503, false},
		"gasto negativo":     {`{"status":"completed","steps":[],"usage":{"total_tokens":-9}}`, "modelo_sem_resposta", 200, 503, false},
		"não é JSON":         {`<html>`, "modelo_sem_resposta", 200, 503, false},
	} {
		t.Run(nome, func(t *testing.T) {
			c, g := cenaComGemini(t)
			g.devolve(caso.dele, caso.corpo)
			r := c.pergunta(perguntaSobre("oi"))
			confereCodigo(t, r, caso.codigo)
			if motivoDa(t, r) != caso.motivo || strings.Contains(r.corpo, "segredo") {
				t.Fatalf("veio %s", r.corpo)
			}
			_, acerto, sim := c.umGasto()
			if sim != caso.volta || acerto != (acertado{}) {
				t.Fatalf("acertou=%v com %+v", sim, acerto)
			}
		})
	}
}

func TestAConexaoQueCaiNoMeioDeixaAReserva(t *testing.T) {
	c, g := cenaComGemini(t)
	g.trava.Lock()
	g.responde = func(http.ResponseWriter, *http.Request) { panic(http.ErrAbortHandler) }
	g.trava.Unlock()
	confereCodigo(t, c.pergunta(perguntaSobre("oi")), 503)
	if _, _, sim := c.umGasto(); sim {
		t.Fatal("devolveu a reserva sem saber se o modelo gastou")
	}
	if n := g.pedidos.Load(); n != 1 {
		t.Fatalf("perguntou %d vezes", n)
	}
}

func TestOAcertoQueNaoChegouVaiDeNovo(t *testing.T) {
	c, _ := cenaComGemini(t)
	c.central.cofre.muda(func(f *cofre) { f.fora = true })
	confereCodigo(t, c.pergunta(perguntaSobre("oi")), 200)
	c.entrada.modelo.MandaAcertos(t.Context())
	if _, _, sim := c.umGasto(); sim {
		t.Fatal("a central estava fora")
	}
	c.central.cofre.muda(func(f *cofre) { f.fora = false })
	c.entrada.modelo.MandaAcertos(t.Context())
	if _, acerto, _ := c.umGasto(); acerto.Total != 970 {
		t.Fatalf("acertou %+v", acerto)
	}
	c.entrada.modelo.MandaAcertos(t.Context())
	c.central.cofre.muda(func(f *cofre) {
		if f.tentativa != 3 {
			t.Errorf("mandou %d vezes", f.tentativa)
		}
	})
}

func TestQuemDesisteNoMeioNaoDeixaAContaAberta(t *testing.T) {
	c, g := cenaComGemini(t)
	chegou, segue := make(chan struct{}), make(chan struct{})
	g.trava.Lock()
	g.responde = func(w http.ResponseWriter, _ *http.Request) {
		close(chegou)
		<-segue
		_, _ = io.WriteString(w, respostaDoGemini)
	}
	g.trava.Unlock()
	pedido, _ := http.NewRequestWithContext(t.Context(), http.MethodPost, c.porta.URL+"/modelo", strings.NewReader(perguntaSobre("oi")))
	pedido.Header.Set("X-Prova", c.provas.prova(nil))
	pedido.Header.Set("Authorization", "Bearer "+c.crachaDoAssistente())
	apressado := &http.Client{Timeout: 200 * time.Millisecond}
	if r, err := apressado.Do(pedido); err == nil {
		_ = r.Body.Close()
		t.Fatal("devia ter desistido")
	}
	<-chegou
	close(segue)
	for range 50 {
		if _, acerto, sim := c.umGasto(); sim && acerto.Total == 970 {
			return
		}
		time.Sleep(20 * time.Millisecond)
	}
	t.Fatal("o gasto não foi acertado")
}

func TestAFrequenciaEAMesmaContaDeMcp(t *testing.T) {
	c, _ := cenaComGemini(t)
	c.entrada.limite.Guarda(3)
	bruno := c.crachaDoAssistente()
	confereCodigo(t, c.usa(bruno, consulta), 200)
	confereCodigo(t, c.usa(bruno, consulta), 200)
	confereCodigo(t, c.pergunta(perguntaSobre("oi")), 200)
	r := c.pergunta(perguntaSobre("oi"))
	confereCodigo(t, r, 429)
	if motivoDa(t, r) != "frequencia" || r.cabecalhos.Get("Retry-After") == "" {
		t.Fatalf("veio %s", r.corpo)
	}
	c.umaRecusa("Chamadas demais em um minuto", "bruno")
}

func TestNoMaximo20PerguntasAoMesmoTempo(t *testing.T) {
	c, g := cenaComGemini(t)
	var agora, maior atomic.Int32
	g.trava.Lock()
	g.responde = func(w http.ResponseWriter, _ *http.Request) {
		n := agora.Add(1)
		for antes := maior.Load(); n > antes && !maior.CompareAndSwap(antes, n); antes = maior.Load() {
			continue
		}
		time.Sleep(50 * time.Millisecond)
		agora.Add(-1)
		_, _ = io.WriteString(w, respostaDoGemini)
	}
	g.trava.Unlock()
	var grupo sync.WaitGroup
	prova, cracha := c.provas.prova(nil), c.crachaDoAssistente()
	for range 50 {
		grupo.Go(func() { confereCodigo(t, c.perguntaCom(prova, cracha, perguntaSobre("oi")), 200) })
	}
	grupo.Wait()
	if n := maior.Load(); n != 20 {
		t.Fatalf("foram %d ao mesmo tempo", n)
	}
}
