package negocio

import (
	"context"
	"crypto/rand"
	"errors"
	"fmt"
	"log/slog"
	"slices"
	"sync"
	"time"
)

const (
	// Uma por minuto, por motivo e por origem. Passou disso, o que é novo se soma numa linha só: um ataque não enche a memória.
	recusasGuardadas = 10_000
	muitosEnderecos  = "muitos endereços"
	porEnvio         = 200
	bytesPorEnvio    = 50_000 // a central recusa corpo acima de 64 KB
	bytesDosNomes    = 120    // o que o JSON acrescenta a cada recusa
)

// ErrEnvioRecusado é a central dizendo que não entendeu o envio: mandar o mesmo de novo não adianta.
var ErrEnvioRecusado = errors.New("a central recusou o envio")

// Recusa é uma chamada que não passou daqui. Pessoa e IA ficam vazias quando o crachá não valia: ali, nem o nome escrito é confiável.
type Recusa struct {
	Minuto time.Time
	Motivo string
	Origem string
	Quem   Quem
}

// Somada é a mesma recusa, com quantas vezes aconteceu no minuto.
type Somada struct {
	Recusa
	Quantidade int
}

// Envio é o que se manda à central de uma vez. O id não muda enquanto ela não responder: assim ela não soma duas vezes.
type Envio struct {
	ID      string
	Recusas []Somada
}

// Central recebe as recusas e diz o limite.
type Central interface {
	Manda(ctx context.Context, envio Envio) error
	Regras(ctx context.Context) (int, error)
}

// Recusas soma o que foi recusado até a central receber.
type Recusas struct {
	Agora func() time.Time

	trava  sync.Mutex
	soma   map[Recusa]int
	envio  *Envio // o que já saiu e ainda não foi confirmado
	mandar sync.Mutex
}

// NovasRecusas começa vazia.
func NovasRecusas() *Recusas {
	return &Recusas{Agora: time.Now, soma: map[Recusa]int{}}
}

// Conta uma recusa neste minuto.
func (r *Recusas) Conta(motivo, origem string, quem Quem) {
	r.trava.Lock()
	defer r.trava.Unlock()
	esta := Recusa{Minuto: r.Agora().UTC().Truncate(time.Minute), Motivo: motivo, Origem: origem, Quem: quem}
	if _, conhecida := r.soma[esta]; !conhecida && len(r.soma) >= recusasGuardadas {
		esta.Origem, esta.Quem = muitosEnderecos, Quem{}
	}
	r.soma[esta]++
}

// Manda um envio à central, se houver o que mandar. Sem resposta, o mesmo envio sai de novo na próxima vez.
func (r *Recusas) Manda(ctx context.Context, central Central) {
	r.mandar.Lock()
	defer r.mandar.Unlock()
	envio := r.proximo()
	if envio == nil {
		return
	}
	err := central.Manda(ctx, *envio)
	if err != nil && !errors.Is(err, ErrEnvioRecusado) {
		slog.Warn("as recusas não chegaram à central, e vão de novo", "erro", err)
		return
	}
	if err != nil {
		slog.Error("a central não aceitou um envio de recusas", "erro", err, "quantas", len(envio.Recusas))
	}
	r.trava.Lock()
	defer r.trava.Unlock()
	r.envio = nil
}

func (r *Recusas) proximo() *Envio {
	r.trava.Lock()
	defer r.trava.Unlock()
	if r.envio != nil || len(r.soma) == 0 {
		return r.envio
	}
	todas := make([]Somada, 0, len(r.soma))
	for esta, quantidade := range r.soma {
		todas = append(todas, Somada{esta, quantidade})
	}
	slices.SortFunc(todas, func(a, b Somada) int { return a.Minuto.Compare(b.Minuto) })
	r.envio = &Envio{ID: novoID(), Recusas: todas[:quantasCabem(todas)]}
	for _, esta := range r.envio.Recusas {
		delete(r.soma, esta.Recusa)
	}
	return r.envio
}

func quantasCabem(todas []Somada) int {
	bytes := 0
	for i, r := range todas {
		bytes += bytesDosNomes + len(r.Motivo) + len(r.Origem) + len(r.Quem.Pessoa) + len(r.Quem.IA)
		if i == porEnvio || (i > 0 && bytes > bytesPorEnvio) {
			return i
		}
	}
	return len(todas)
}

func novoID() string {
	b := make([]byte, 16)
	_, _ = rand.Read(b) // nunca falha: o Go para o programa antes
	b[6], b[8] = b[6]&0x0f|0x40, b[8]&0x3f|0x80
	return fmt.Sprintf("%x-%x-%x-%x-%x", b[:4], b[4:6], b[6:8], b[8:10], b[10:])
}
