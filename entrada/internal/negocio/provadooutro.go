package negocio

import (
	"context"
	"crypto/ecdsa"
	"crypto/sha512"
	"encoding/base64"
	"errors"
	"fmt"
	"log/slog"
	"math/big"
	"strings"
	"sync"
	"sync/atomic"
	"time"
)

const (
	provaMaxima        = 4096 // letras: a de verdade tem umas 300
	metadeDaAssinatura = 48   // bytes: a curva dele é a P-384
)

// ErrProva é uma prova que não vale: falta, venceu, é de outro programa ou para outro.
var ErrProva = errors.New("prova recusada")

// ChavesDoAssistente busca as chaves públicas com que o assistente assina, pelo nome (kid).
type ChavesDoAssistente interface {
	Busca(ctx context.Context) (map[string]*ecdsa.PublicKey, error)
}

// ProvaDoAssistente confere se quem chama é o assistente.
type ProvaDoAssistente struct {
	Agora func() time.Time

	chaves    ChavesDoAssistente
	guardadas atomic.Pointer[map[string]*ecdsa.PublicKey]
	trava     sync.Mutex // só para buscar: quem traz uma chave conhecida não espera por ninguém
	buscas    []time.Time
}

// NovaProvaDoAssistente começa sem chave nenhuma: a entrada inicia antes do assistente.
func NovaProvaDoAssistente(chaves ChavesDoAssistente) *ProvaDoAssistente {
	p := &ProvaDoAssistente{Agora: time.Now, chaves: chaves}
	p.guardadas.Store(&map[string]*ecdsa.PublicKey{})
	return p
}

// Confere devolve ErrProva se ela não serve.
func (p *ProvaDoAssistente) Confere(ctx context.Context, prova string) error {
	pedacos := strings.Split(prova, ".")
	if len(prova) > provaMaxima || len(pedacos) != 3 {
		return fmt.Errorf("%w: falta ou não é um JWT", ErrProva)
	}
	var topo cabeca
	if !abre(pedacos[0], &topo) || topo.Algoritmo != "ES384" || topo.Criticos != nil {
		return fmt.Errorf("%w: não é ES384", ErrProva)
	}
	// Nada do que está escrito nela vale antes de a assinatura ser conferida.
	chave := p.chave(ctx, topo.Chave)
	if chave == nil || !assinouES384(chave, pedacos[0]+"."+pedacos[1], pedacos[2]) {
		return fmt.Errorf("%w: chave desconhecida ou assinatura errada", ErrProva)
	}
	return p.serve(pedacos[1])
}

// serve lê para quem ela é e até quando vale. Só depois da assinatura.
func (p *ProvaDoAssistente) serve(pedaco string) error {
	var dados struct {
		De    string `json:"iss"`
		Para  string `json:"aud"`
		Vence int64  `json:"exp"`
	}
	if !abre(pedaco, &dados) || dados.De != assistente || dados.Para != "entrada" {
		return fmt.Errorf("%w: feita por outro programa ou para outro", ErrProva)
	}
	if falta := time.Unix(dados.Vence, 0).Sub(p.Agora()); falta <= 0 || falta > validadeDaProva {
		return fmt.Errorf("%w: fora do prazo", ErrProva)
	}
	return nil
}

// chave procura entre as guardadas. Um nome desconhecido pode ser o assistente reiniciado, e vale perguntar de novo, mas poucas vezes:
// senão, cada prova inventada viraria um pedido a ele.
func (p *ProvaDoAssistente) chave(ctx context.Context, nome string) *ecdsa.PublicKey {
	if chave := (*p.guardadas.Load())[nome]; chave != nil {
		return chave
	}
	p.trava.Lock()
	defer p.trava.Unlock()
	if chave := (*p.guardadas.Load())[nome]; chave != nil || !p.podeBuscar() { // alguém buscou enquanto esta esperava
		return chave
	}
	novas, err := p.chaves.Busca(context.WithoutCancel(ctx)) // a chave serve a todos: quem pediu desistir não importa
	if err != nil {
		slog.Warn("as chaves do assistente não vieram", "erro", err)
		return nil
	}
	p.guardadas.Store(&novas)
	return novas[nome]
}

func (p *ProvaDoAssistente) podeBuscar() bool {
	agora := p.Agora()
	for len(p.buscas) > 0 && agora.Sub(p.buscas[0]) >= janelaDeBuscas {
		p.buscas = p.buscas[1:]
	}
	if len(p.buscas) >= buscasPorJanela {
		return false
	}
	p.buscas = append(p.buscas, agora)
	return true
}

func assinouES384(chave *ecdsa.PublicKey, texto, assinatura string) bool {
	b, err := base64.RawURLEncoding.DecodeString(assinatura)
	if err != nil || len(b) != 2*metadeDaAssinatura {
		return false
	}
	resumo := sha512.Sum384([]byte(texto))
	return ecdsa.Verify(chave, resumo[:], new(big.Int).SetBytes(b[:metadeDaAssinatura]), new(big.Int).SetBytes(b[metadeDaAssinatura:]))
}
