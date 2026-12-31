package negocio

import (
	"context"
	"errors"
	"log/slog"
	"maps"
	"sync"
	"time"
)

const (
	perguntasJuntas    = 20
	esperaPelaVez      = 2 * time.Second
	esperaDoModelo     = 20 * time.Second
	esperaDoAcerto     = 1500 * time.Millisecond
	acertosGuardados   = 10_000
	entreAcertos       = 10 * time.Second
	esperaDeCadaAcerto = 3 * time.Second
)

// Modelo responde a uma pergunta: o Gemini ou o de demonstração. O erro é um dos três ErrModelo ou ErrPerguntaRecusada.
type Modelo interface {
	Nome() string
	Pergunta(ctx context.Context, p Pergunta) (Resposta, error)
}

// Cofre guarda os gastos: é a central.
type Cofre interface {
	Reserva(ctx context.Context, cracha string, g Gasto) error
	Acerta(ctx context.Context, id string, uso Uso) error
}

// Contador pergunta ao modelo sem nunca passar do teto: reserva o máximo, pergunta e troca pelo gasto real.
type Contador struct {
	modelo Modelo
	cofre  Cofre
	vagas  chan struct{}
	espera time.Duration // pela resposta do modelo

	trava     sync.Mutex
	pendentes map[string]Uso // acertos que a central ainda não confirmou
}

// NovoContador espera a resposta do modelo por 20 segundos.
func NovoContador(modelo Modelo, cofre Cofre) *Contador {
	return &Contador{modelo: modelo, cofre: cofre, vagas: make(chan struct{}, perguntasJuntas), espera: esperaDoModelo, pendentes: map[string]Uso{}}
}

// Modelo é o nome do que responde.
func (c *Contador) Modelo() string { return c.modelo.Nome() }

// Pergunta devolve a resposta, NaoReservou ou um dos erros deste pacote. O tamanho é o do que o assistente mandou, em bytes.
func (c *Contador) Pergunta(ctx context.Context, cracha string, p Pergunta, tamanho int) (Resposta, error) {
	// A vez vem antes da reserva: quem desiste na fila não deixa nada separado.
	if !c.pegaVaga(ctx) {
		return Resposta{}, ErrModeloOcupado
	}
	defer func() { <-c.vagas }()
	// Daqui em diante, quem chamou pode desistir, e a conta ainda tem de fechar.
	ctx = context.WithoutCancel(ctx)
	gasto := reservaDe(tamanho, c.modelo.Nome())
	if err := c.cofre.Reserva(ctx, cracha, gasto); err != nil {
		if errors.Is(err, ErrReservaSemResposta) {
			// Ela pode ter reservado, e o modelo não foi chamado: a reserva volta quando a central responder.
			c.guarda(gasto.ID, Uso{})
		}
		return Resposta{}, err
	}
	comPrazo, solta := context.WithTimeout(ctx, c.espera)
	defer solta()
	resposta, err := c.modelo.Pergunta(comPrazo, p)
	if errors.Is(err, ErrModeloSemResposta) {
		return Resposta{}, err // pode ter gastado: a reserva fica valendo como gasto
	}
	c.acerta(ctx, gasto.ID, resposta.Uso) // na recusa, tudo zero: a reserva volta inteira
	return resposta, err
}

func (c *Contador) pegaVaga(ctx context.Context) bool {
	select {
	case c.vagas <- struct{}{}:
		return true
	case <-ctx.Done():
	case <-time.After(esperaPelaVez):
	}
	return false
}

func (c *Contador) acerta(ctx context.Context, id string, uso Uso) {
	ctx, solta := context.WithTimeout(ctx, esperaDoAcerto)
	defer solta()
	if err := c.cofre.Acerta(ctx, id, uso); err != nil {
		slog.Warn("um acerto não chegou à central, e vai de novo", "erro", err)
		c.guarda(id, uso)
	}
}

func (c *Contador) guarda(id string, uso Uso) {
	c.trava.Lock()
	defer c.trava.Unlock()
	if len(c.pendentes) >= acertosGuardados {
		slog.Error("acertos demais à espera da central: esta reserva fica valendo como gasto", "reserva", id)
		return
	}
	c.pendentes[id] = uso
}

// MandaAcertos tenta de novo os que não chegaram. A central conta cada um só uma vez.
func (c *Contador) MandaAcertos(ctx context.Context) {
	c.trava.Lock()
	esperando := maps.Clone(c.pendentes)
	c.trava.Unlock()
	for id, uso := range esperando {
		if err := c.acertaDeNovo(ctx, id, uso); err != nil && !errors.Is(err, ErrReservaDesconhecida) {
			slog.Warn("os acertos ainda não chegaram à central", "erro", err, "quantos", len(esperando))
			return // ela continua fora: não adianta mandar os outros agora
		}
		c.trava.Lock()
		delete(c.pendentes, id)
		c.trava.Unlock()
	}
}

func (c *Contador) acertaDeNovo(ctx context.Context, id string, uso Uso) error {
	ctx, solta := context.WithTimeout(ctx, esperaDeCadaAcerto)
	defer solta()
	return c.cofre.Acerta(ctx, id, uso)
}

// RepeteAcertos corre até o contexto acabar.
func RepeteAcertos(ctx context.Context, contador *Contador) {
	for dorme(ctx, entreAcertos) {
		contador.MandaAcertos(ctx)
	}
}
