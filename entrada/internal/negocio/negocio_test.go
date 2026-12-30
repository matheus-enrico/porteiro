package negocio

import (
	"context"
	"crypto/rsa"
	"errors"
	"fmt"
	"math/big"
	"strings"
	"sync"
	"testing"
	"time"
)

// relogio só anda quando o teste manda. Tem trava porque o chaveiro também o lê à parte, enquanto renova as chaves.
type relogio struct {
	trava sync.Mutex
	agora time.Time
}

func (r *relogio) Agora() time.Time {
	r.trava.Lock()
	defer r.trava.Unlock()
	return r.agora
}

func (r *relogio) passa(d time.Duration) {
	r.trava.Lock()
	defer r.trava.Unlock()
	r.agora = r.agora.Add(d)
}

func novoRelogio() *relogio {
	return &relogio{agora: time.Date(2026, 12, 30, 10, 0, 5, 0, time.UTC)}
}

func TestAFrequenciaAndaComOTempo(t *testing.T) {
	r, f, ana := novoRelogio(), NovaFrequencia(), Quem{"ana", "codex"}
	f.Agora = r.Agora
	for i := range 3 {
		if espera := f.Espera(ana, true, 3); espera != 0 {
			t.Fatalf("a %dª esperou %s", i+1, espera)
		}
		r.passa(10 * time.Second)
	}
	if espera := f.Espera(ana, true, 3); espera != 30*time.Second {
		t.Fatalf("esperava 30s, veio %s", espera)
	}
	// O limite baixou para 1: só a última das três ainda ocupa o lugar.
	if espera := f.Espera(ana, true, 1); espera != 50*time.Second {
		t.Fatalf("esperava 50s, veio %s", espera)
	}
	r.passa(30 * time.Second)
	if espera := f.Espera(ana, true, 3); espera != 0 {
		t.Fatalf("a primeira saiu da conta, e ainda esperou %s", espera)
	}
	r.passa(2 * time.Minute)
	f.Espera(Quem{"bruno", "codex"}, true, 3)
	if len(f.recentes) != 1 {
		t.Fatalf("ficaram %d contas na memória", len(f.recentes))
	}
}

type fonte struct {
	nome   string
	erro   error
	buscas chan struct{}
}

func (f *fonte) Busca(context.Context) (map[string]*rsa.PublicKey, error) {
	f.buscas <- struct{}{}
	if f.erro != nil {
		return nil, f.erro
	}
	return map[string]*rsa.PublicKey{f.nome: {N: big.NewInt(1), E: 3}}, nil
}

func TestAsChavesValemEnquantoOKeycloakEstaParadoMasNaoParaSempre(t *testing.T) {
	r, f := novoRelogio(), &fonte{nome: "a", buscas: make(chan struct{}, 100)}
	c := NovoChaveiro(f)
	c.Agora = r.Agora
	usa := func(nome string) error { _, err := c.Chave(t.Context(), nome); return err }
	if err := usa("a"); err != nil {
		t.Fatal(err)
	}
	<-f.buscas

	f.erro = errors.New("parado")
	r.passa(6 * time.Minute)
	if err := usa("a"); err != nil {
		t.Fatal(err)
	}
	select { // perguntou de novo, à parte
	case <-f.buscas:
	case <-time.After(5 * time.Second):
		t.Fatal("as chaves ficaram velhas, e ninguém perguntou de novo")
	}
	r.passa(4*time.Minute + 59*time.Second)
	if err := usa("a"); err != nil {
		t.Fatal(err)
	}
	r.passa(2 * time.Second)
	if err := usa("a"); !errors.Is(err, ErrLoginFora) {
		t.Fatalf("aos 11 minutos, veio %v", err)
	}
}

type centralQueGuarda struct{ envios []Envio }

func (c *centralQueGuarda) Regras(context.Context) (int, error) { return 60, nil }
func (c *centralQueGuarda) Manda(_ context.Context, e Envio) error {
	c.envios = append(c.envios, e)
	return nil
}

func TestUmAtaqueDeMuitosEnderecosNaoEncheAMemoriaNemPerdeAConta(t *testing.T) {
	r, recusas, central := novoRelogio(), NovasRecusas(), &centralQueGuarda{}
	recusas.Agora = r.Agora
	for i := range 25_000 {
		recusas.Conta("Crachá recusado: vencido", fmt.Sprintf("10.0.%d.%d", i/250, i%250), Quem{})
	}
	if len(recusas.soma) > recusasGuardadas+1 {
		t.Fatalf("ficaram %d na memória", len(recusas.soma))
	}
	total := 0
	for len(recusas.soma) > 0 {
		recusas.Manda(t.Context(), central)
	}
	for _, envio := range central.envios {
		if len(envio.Recusas) > porEnvio {
			t.Fatalf("um envio com %d", len(envio.Recusas))
		}
		for _, s := range envio.Recusas {
			total += s.Quantidade
		}
	}
	if total != 25_000 {
		t.Fatalf("a soma deu %d", total)
	}
}

func TestEnvioCabeNoLimiteDaCentral(t *testing.T) {
	recusas, central := NovasRecusas(), &centralQueGuarda{}
	for i := range 200 {
		recusas.Conta("Chamadas demais em um minuto", "10.0.0.1", Quem{Pessoa: fmt.Sprint(i, strings.Repeat("x", 250)), IA: strings.Repeat("y", 250)})
	}
	recusas.Manda(t.Context(), central)
	if n := len(central.envios[0].Recusas); n < 50 || n > 80 {
		t.Fatalf("o primeiro envio levou %d", n)
	}
}
