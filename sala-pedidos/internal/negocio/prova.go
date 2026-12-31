package negocio

import (
	"context"
	"crypto/ecdsa"
	"crypto/sha256"
	"encoding/base64"
	"encoding/json"
	"errors"
	"fmt"
	"math/big"
	"strings"
	"sync"
	"sync/atomic"
	"time"
)

const (
	validadeDaProva = 30 * time.Second
	janelaDeBuscas  = 30 * time.Second
	buscasPorJanela = 2
	tamanhoMaximo   = 4096 // letras de uma prova: a de verdade tem umas 250
	metade          = 32   // a assinatura ES256 são dois números de 32 bytes
)

var errProva = errors.New("prova recusada")

// Chaves busca as chaves públicas de quem assina, pelo nome (kid).
type Chaves interface {
	Busca(ctx context.Context) (map[string]*ecdsa.PublicKey, error)
}

// Porteiro confere a prova: um JWT ES256 curto, que diz que programa está chamando e a quem.
type Porteiro struct {
	Agora func() time.Time

	de, para  string
	chaves    Chaves
	guardadas atomic.Pointer[map[string]*ecdsa.PublicKey]
	trava     sync.Mutex // só para buscar: quem traz uma chave conhecida não espera por ninguém
	buscas    []time.Time
}

// NovoPorteiro só aceita prova feita por `de` e para `para`.
func NovoPorteiro(de, para string, chaves Chaves) *Porteiro {
	p := &Porteiro{Agora: time.Now, de: de, para: para, chaves: chaves}
	p.guardadas.Store(&map[string]*ecdsa.PublicKey{})
	return p
}

type cabeca struct {
	Algoritmo string `json:"alg"`
	Chave     string `json:"kid"`
}

type dadosDaProva struct {
	De    string `json:"iss"`
	Para  string `json:"aud"`
	Vence int64  `json:"exp"`
}

// Confere devolve erro se a prova não serve. Nada do que está escrito nela vale antes de a assinatura ser conferida.
func (p *Porteiro) Confere(ctx context.Context, prova string) error {
	pedacos := strings.Split(prova, ".")
	if len(prova) > tamanhoMaximo || len(pedacos) != 3 {
		return fmt.Errorf("%w: falta ou não é um JWT", errProva)
	}
	var c cabeca
	if err := abre(pedacos[0], &c); err != nil || c.Algoritmo != "ES256" {
		return fmt.Errorf("%w: não é ES256", errProva)
	}
	chave, err := p.chave(ctx, c.Chave)
	if err != nil {
		return err
	}
	if !assinou(chave, pedacos[0]+"."+pedacos[1], pedacos[2]) {
		return fmt.Errorf("%w: assinatura errada", errProva)
	}
	return p.confereDados(pedacos[1])
}

func (p *Porteiro) confereDados(pedaco string) error {
	var d dadosDaProva
	if err := abre(pedaco, &d); err != nil {
		return fmt.Errorf("%w: dados fora do formato", errProva)
	}
	if d.De != p.de || d.Para != p.para {
		return fmt.Errorf("%w: feita por outro programa ou para outro", errProva)
	}
	falta := time.Unix(d.Vence, 0).Sub(p.Agora())
	if falta <= 0 || falta > validadeDaProva {
		return fmt.Errorf("%w: fora do prazo", errProva)
	}
	return nil
}

// chave procura entre as guardadas. Um nome desconhecido pode ser a central reiniciada, e vale perguntar de novo, mas poucas
// vezes: senão, cada prova inventada viraria um pedido a ela.
func (p *Porteiro) chave(ctx context.Context, nome string) (*ecdsa.PublicKey, error) {
	if chave := (*p.guardadas.Load())[nome]; chave != nil {
		return chave, nil
	}
	p.trava.Lock()
	defer p.trava.Unlock()
	if chave := (*p.guardadas.Load())[nome]; chave != nil { // alguém buscou enquanto esta esperava
		return chave, nil
	}
	if !p.podeBuscar() {
		return nil, fmt.Errorf("%w: chave desconhecida", errProva)
	}
	novas, err := p.chaves.Busca(context.WithoutCancel(ctx)) // a chave serve a todos: quem pediu desistir não importa
	if err != nil {
		return nil, fmt.Errorf("%w: %w", errProva, err)
	}
	p.guardadas.Store(&novas)
	if chave := novas[nome]; chave != nil {
		return chave, nil
	}
	return nil, fmt.Errorf("%w: chave desconhecida", errProva)
}

func (p *Porteiro) podeBuscar() bool {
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

func abre(pedaco string, destino any) error {
	texto, err := base64.RawURLEncoding.DecodeString(pedaco)
	if err != nil {
		return err
	}
	return json.Unmarshal(texto, destino)
}

func assinou(chave *ecdsa.PublicKey, texto, assinatura string) bool {
	b, err := base64.RawURLEncoding.DecodeString(assinatura)
	if err != nil || len(b) != 2*metade {
		return false
	}
	resumo := sha256.Sum256([]byte(texto))
	return ecdsa.Verify(chave, resumo[:], new(big.Int).SetBytes(b[:metade]), new(big.Int).SetBytes(b[metade:]))
}
