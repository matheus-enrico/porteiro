package dados

import (
	"context"
	"crypto/ecdsa"
	"crypto/elliptic"
	"encoding/base64"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"time"
)

const (
	esperaDasChaves  = time.Second
	tamanhoDasChaves = 64 << 10
	coordenada       = 32 // bytes de cada número de um ponto da curva P-256
)

// Chaves busca as chaves públicas com que a central assina as provas.
type Chaves struct {
	endereco string
	rede     *http.Client
}

// NovasChaves recebe o endereço configurado da central. É o único lugar de onde uma chave é aceita.
func NovasChaves(central string) Chaves {
	// Sem proxy: é conversa entre programas da casa.
	return Chaves{endereco: central + "/interno/chaves", rede: &http.Client{Timeout: esperaDasChaves, Transport: &http.Transport{}}}
}

type chavePublica struct {
	Tipo  string `json:"kty"`
	Curva string `json:"crv"`
	Nome  string `json:"kid"`
	X     string `json:"x"`
	Y     string `json:"y"`
}

// Busca devolve as chaves de agora, pelo nome (kid).
func (c Chaves) Busca(ctx context.Context) (map[string]*ecdsa.PublicKey, error) {
	pedido, err := http.NewRequestWithContext(ctx, http.MethodGet, c.endereco, nil)
	if err != nil {
		return nil, fmt.Errorf("buscar as chaves da central: %w", err)
	}
	resposta, err := c.rede.Do(pedido)
	if err != nil {
		return nil, fmt.Errorf("buscar as chaves da central: %w", err)
	}
	defer func() { _ = resposta.Body.Close() }()
	if resposta.StatusCode != http.StatusOK {
		return nil, fmt.Errorf("buscar as chaves da central: ela respondeu %d", resposta.StatusCode)
	}
	var lidas struct {
		Chaves []chavePublica `json:"keys"`
	}
	if err := json.NewDecoder(io.LimitReader(resposta.Body, tamanhoDasChaves)).Decode(&lidas); err != nil {
		return nil, fmt.Errorf("ler as chaves da central: %w", err)
	}
	chaves := map[string]*ecdsa.PublicKey{}
	for _, lida := range lidas.Chaves {
		chave, err := lida.abre()
		if err != nil {
			return nil, fmt.Errorf("ler a chave %q da central: %w", lida.Nome, err)
		}
		chaves[lida.Nome] = chave
	}
	return chaves, nil
}

func (c chavePublica) abre() (*ecdsa.PublicKey, error) {
	x, errX := base64.RawURLEncoding.DecodeString(c.X)
	y, errY := base64.RawURLEncoding.DecodeString(c.Y)
	if c.Tipo != "EC" || c.Curva != "P-256" || errX != nil || errY != nil || len(x) != coordenada || len(y) != coordenada {
		return nil, fmt.Errorf("não é uma chave P-256")
	}
	// 4 é o byte que diz "ponto inteiro". A biblioteca confere se ele está na curva.
	return ecdsa.ParseUncompressedPublicKey(elliptic.P256(), append(append([]byte{4}, x...), y...))
}
