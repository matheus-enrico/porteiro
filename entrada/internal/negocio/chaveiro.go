package negocio

import (
	"context"
	"crypto/rsa"
	"log/slog"
	"sync"
	"sync/atomic"
	"time"
)

const (
	guardaChaves = 5 * time.Minute
	// Com o Keycloak parado, quem já entrou termina de usar o crachá, que vale 5 minutos. Mais do que isso, uma chave trocada
	// seria aceita para sempre.
	guardaSemKeycloak = 11 * time.Minute
	janelaDeBuscas    = 30 * time.Second
	buscasPorJanela   = 2
	entreTentativas   = time.Second
)

// FonteDeChaves pergunta ao Keycloak as chaves públicas de agora, pelo nome (kid).
type FonteDeChaves interface {
	Busca(ctx context.Context) (map[string]*rsa.PublicKey, error)
}

// Chaveiro guarda as chaves públicas do Keycloak.
type Chaveiro struct {
	Agora func() time.Time

	fonte     FonteDeChaves
	guardadas atomic.Pointer[molho]
	trava     sync.Mutex // só para buscar: quem traz uma chave conhecida não espera por ninguém
	buscas    []time.Time
	falhou    time.Time
	renovando atomic.Bool
}

type molho struct {
	chaves map[string]*rsa.PublicKey
	em     time.Time
}

// NovoChaveiro começa vazio: a entrada inicia mesmo com o Keycloak parado.
func NovoChaveiro(fonte FonteDeChaves) *Chaveiro {
	return &Chaveiro{Agora: time.Now, fonte: fonte}
}

// Chave devolve ErroDeCracha se ninguém conhece esse nome, e ErrLoginFora se não há chave nenhuma para comparar.
func (c *Chaveiro) Chave(ctx context.Context, nome string) (*rsa.PublicKey, error) {
	if molho := c.serve(); molho != nil && molho.chaves[nome] != nil {
		if c.Agora().Sub(molho.em) >= guardaChaves {
			c.renova(ctx)
		}
		return molho.chaves[nome], nil
	}
	return c.procura(ctx, nome)
}

// serve devolve as guardadas, ou nada se já passaram do prazo.
func (c *Chaveiro) serve() *molho {
	if molho := c.guardadas.Load(); molho != nil && c.Agora().Sub(molho.em) < guardaSemKeycloak {
		return molho
	}
	return nil
}

// procura trata um nome desconhecido. Pode ser uma troca no Keycloak, e vale perguntar de novo, mas poucas vezes: senão, cada crachá
// inventado viraria um pedido a ele.
func (c *Chaveiro) procura(ctx context.Context, nome string) (*rsa.PublicKey, error) {
	c.trava.Lock()
	defer c.trava.Unlock()
	if molho := c.serve(); molho != nil && molho.chaves[nome] != nil { // alguém buscou enquanto esta esperava
		return molho.chaves[nome], nil
	}
	c.busca(ctx)
	molho := c.serve()
	if molho == nil {
		return nil, ErrLoginFora
	}
	if chave := molho.chaves[nome]; chave != nil {
		return chave, nil
	}
	return nil, ErroDeCracha{malFeito}
}

// renova busca à parte: quem chamou já tem a chave de que precisa.
func (c *Chaveiro) renova(ctx context.Context) {
	if !c.renovando.CompareAndSwap(false, true) {
		return
	}
	go func() {
		defer c.renovando.Store(false)
		c.trava.Lock()
		defer c.trava.Unlock()
		c.busca(ctx)
	}()
}

// busca troca as guardadas, se ainda puder perguntar. Só com a trava.
func (c *Chaveiro) busca(ctx context.Context) {
	if !c.podeBuscar() {
		return
	}
	novas, err := c.fonte.Busca(context.WithoutCancel(ctx)) // a chave serve a todos: quem pediu desistir não importa
	if err != nil {
		slog.Error("as chaves do Keycloak não vieram", "erro", err)
		c.falhou = c.Agora()
		return
	}
	c.guardadas.Store(&molho{chaves: novas, em: c.Agora()})
}

func (c *Chaveiro) podeBuscar() bool {
	agora := c.Agora()
	if c.serve() == nil {
		// Sem chave nenhuma ninguém entra: tenta a cada segundo. Contado do fim da falha, para a fila que esperou não tentar um por um.
		return agora.Sub(c.falhou) >= entreTentativas
	}
	for len(c.buscas) > 0 && agora.Sub(c.buscas[0]) >= janelaDeBuscas {
		c.buscas = c.buscas[1:]
	}
	if len(c.buscas) >= buscasPorJanela {
		return false
	}
	c.buscas = append(c.buscas, agora)
	return true
}
