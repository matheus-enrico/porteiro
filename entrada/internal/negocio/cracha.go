// Package negocio tem as regras da entrada: que crachá passa, quantas chamadas cabem e como as recusas são somadas.
package negocio

import (
	"context"
	"crypto"
	"crypto/rsa"
	"crypto/sha256"
	"encoding/base64"
	"encoding/json"
	"errors"
	"slices"
	"strings"
	"time"
)

const (
	painel        = "painel"
	tamanhoMaximo = 16 << 10 // letras de um crachá: o de verdade tem umas 1.500
	malFeito      = "assinatura ou formato inválido"
)

// ErrLoginFora quer dizer que não dá para conferir crachá nenhum, porque o Keycloak não respondeu.
var ErrLoginFora = errors.New("não consegui as chaves do Keycloak")

// Quem é a pessoa e a IA, tiradas só do crachá.
type Quem struct {
	Pessoa string
	IA     string
}

// ErroDeCracha é um crachá que não vale. O motivo vai para o histórico, e não para quem chamou.
type ErroDeCracha struct{ Motivo string }

func (e ErroDeCracha) Error() string { return "crachá recusado: " + e.Motivo }

// ErroDeLugar é um crachá bom, mas feito para o painel.
type ErroDeLugar struct{ Quem Quem }

func (e ErroDeLugar) Error() string { return "crachá de " + e.Quem.IA + " usado no lugar errado" }

// Conferente diz se um crachá vale aqui. A central confere tudo de novo.
type Conferente struct {
	Agora func() time.Time

	chaves           *Chaveiro
	emissor          string
	destinosDaIA     []string
	destinosDoPainel []string
}

// NovoConferente recebe o emissor esperado e os endereços da entrada e da central. Com "resource" no pedido de login, o destino do
// crachá é um deles. Sem ele, é o nome do servidor no Keycloak.
func NovoConferente(chaves *Chaveiro, emissor, entrada, central string) *Conferente {
	return &Conferente{Agora: time.Now, chaves: chaves, emissor: emissor,
		destinosDaIA: []string{"central-mcp", entrada + "/mcp"}, destinosDoPainel: []string{"central-painel", central + "/api"}}
}

// DoAssistente diz se o crachá foi emitido para o assistente: só ele pergunta ao modelo.
func (q Quem) DoAssistente() bool { return q.IA == assistente }

type cabeca struct {
	Algoritmo string `json:"alg"`
	Chave     string `json:"kid"`
	Tipo      string `json:"typ"`
	Criticos  []any  `json:"crit"`
}

// serve recusa o que o Keycloak não faz: outro algoritmo, outro tipo de token ou uma exigência que não se sabe cumprir.
func (c cabeca) serve() bool {
	return c.Algoritmo == "RS256" && c.Criticos == nil && (c.Tipo == "" || strings.EqualFold(c.Tipo, "JWT"))
}

type dadosDoCracha struct {
	Emissor  string   `json:"iss"`
	Destinos destinos `json:"aud"`
	Vence    *float64 `json:"exp"`
	Comeca   *float64 `json:"nbf"`
	Pessoa   string   `json:"preferred_username"`
	IA       string   `json:"azp"`
}

func (d dadosDoCracha) noPrazo(quando time.Time) bool {
	agora := float64(quando.UnixMilli()) / 1000
	return (d.Vence == nil || *d.Vence > agora) && (d.Comeca == nil || *d.Comeca <= agora)
}

func (d dadosDoCracha) completo() bool {
	return d.Vence != nil && strings.TrimSpace(d.Pessoa) != "" && strings.TrimSpace(d.IA) != ""
}

// destinos aceita os dois jeitos do padrão: um texto só ou uma lista.
type destinos []string

func (d *destinos) UnmarshalJSON(texto []byte) error {
	var um string
	if json.Unmarshal(texto, &um) == nil {
		*d = destinos{um}
		return nil
	}
	return json.Unmarshal(texto, (*[]string)(d))
}

// Confere devolve de quem é o crachá, ou ErroDeCracha, ErroDeLugar ou ErrLoginFora.
func (c *Conferente) Confere(ctx context.Context, cracha string) (Quem, error) {
	pedacos := strings.Split(cracha, ".")
	if len(cracha) > tamanhoMaximo || len(pedacos) != 3 {
		return Quem{}, ErroDeCracha{malFeito}
	}
	var topo cabeca
	if !abre(pedacos[0], &topo) || !topo.serve() {
		return Quem{}, ErroDeCracha{malFeito}
	}
	chave, err := c.chaves.Chave(ctx, topo.Chave)
	if err != nil {
		return Quem{}, err
	}
	// Nada do que está escrito vale antes de a assinatura ser conferida.
	if !assinou(chave, pedacos[0]+"."+pedacos[1], pedacos[2]) {
		return Quem{}, ErroDeCracha{malFeito}
	}
	var dados dadosDoCracha
	if !abre(pedacos[1], &dados) {
		return Quem{}, ErroDeCracha{malFeito}
	}
	return c.confereDados(dados)
}

func (c *Conferente) confereDados(d dadosDoCracha) (Quem, error) {
	daIA, doPainel := serve(d.Destinos, c.destinosDaIA), serve(d.Destinos, c.destinosDoPainel)
	switch {
	case !d.noPrazo(c.Agora()):
		return Quem{}, ErroDeCracha{"vencido"}
	case d.Emissor != c.emissor:
		return Quem{}, ErroDeCracha{"de outro emissor"}
	case !daIA && !doPainel:
		return Quem{}, ErroDeCracha{"feito para outro sistema"}
	case !d.completo():
		return Quem{}, ErroDeCracha{"sem prazo ou sem pessoa"}
	}
	quem := Quem{Pessoa: d.Pessoa, IA: d.IA}
	if d.IA == painel || !daIA {
		return Quem{}, ErroDeLugar{quem}
	}
	return quem, nil
}

func serve(destinos, aceitos []string) bool {
	return slices.ContainsFunc(destinos, func(d string) bool { return slices.Contains(aceitos, d) })
}

func abre(pedaco string, destino any) bool {
	texto, err := base64.RawURLEncoding.DecodeString(pedaco)
	return err == nil && json.Unmarshal(texto, destino) == nil
}

func assinou(chave *rsa.PublicKey, texto, assinatura string) bool {
	b, err := base64.RawURLEncoding.DecodeString(assinatura)
	resumo := sha256.Sum256([]byte(texto))
	return err == nil && rsa.VerifyPKCS1v15(chave, crypto.SHA256, resumo[:], b) == nil
}
