// Package dados fala com os outros programas: o Keycloak e a central.
package dados

import (
	"context"
	"crypto/rsa"
	"encoding/base64"
	"encoding/json"
	"fmt"
	"io"
	"log/slog"
	"math/big"
	"net/http"
	"time"
)

const (
	esperaDoKeycloak = 2 * time.Second // as duas perguntas juntas
	tamanhoDaLeitura = 64 << 10
)

// Keycloak responde com as chaves públicas que conferem a assinatura dos crachás.
type Keycloak struct {
	emissor  string
	endereco string
	rede     *http.Client
}

// NovoKeycloak recebe o emissor esperado e o endereço onde perguntar. É o único lugar de onde uma chave de crachá é aceita.
func NovoKeycloak(emissor, endereco string) Keycloak {
	// Sem proxy: é conversa entre programas da casa.
	return Keycloak{emissor: emissor, endereco: endereco, rede: &http.Client{Transport: &http.Transport{}}}
}

type chaveRSA struct {
	Tipo    string `json:"kty"`
	Uso     string `json:"use"`
	Nome    string `json:"kid"`
	Modulo  string `json:"n"`
	Publico string `json:"e"`
}

// Busca pergunta onde estão as chaves, confere que quem respondeu é o emissor esperado e lê todas.
func (k Keycloak) Busca(ctx context.Context) (map[string]*rsa.PublicKey, error) {
	ctx, solta := context.WithTimeout(ctx, esperaDoKeycloak)
	defer solta()
	var anuncio struct {
		Emissor string `json:"issuer"`
		Chaves  string `json:"jwks_uri"`
	}
	if err := k.le(ctx, k.endereco+"/.well-known/openid-configuration", &anuncio); err != nil {
		return nil, err
	}
	if anuncio.Emissor != k.emissor {
		return nil, fmt.Errorf("o anúncio do Keycloak é de %q, e não de %q", anuncio.Emissor, k.emissor)
	}
	var lidas struct {
		Chaves []chaveRSA `json:"keys"`
	}
	if err := k.le(ctx, anuncio.Chaves, &lidas); err != nil {
		return nil, err
	}
	chaves := map[string]*rsa.PublicKey{}
	for _, lida := range lidas.Chaves {
		if lida.Tipo != "RSA" || lida.Uso == "enc" { // ele também publica as de cifrar, que não assinam nada
			continue
		}
		chave, err := lida.abre()
		if err != nil {
			slog.Warn("uma chave do Keycloak não serve", "chave", lida.Nome, "erro", err)
			continue
		}
		chaves[lida.Nome] = chave
	}
	if len(chaves) == 0 {
		return nil, fmt.Errorf("o Keycloak não mostrou nenhuma chave de assinar")
	}
	return chaves, nil
}

func (k Keycloak) le(ctx context.Context, endereco string, destino any) error {
	pedido, err := http.NewRequestWithContext(ctx, http.MethodGet, endereco, nil)
	if err != nil {
		return fmt.Errorf("perguntar ao Keycloak: %w", err)
	}
	resposta, err := k.rede.Do(pedido)
	if err != nil {
		return fmt.Errorf("perguntar ao Keycloak: %w", err)
	}
	defer func() { _ = resposta.Body.Close() }()
	if resposta.StatusCode != http.StatusOK {
		return fmt.Errorf("perguntar ao Keycloak: ele respondeu %d", resposta.StatusCode)
	}
	if err := json.NewDecoder(io.LimitReader(resposta.Body, tamanhoDaLeitura)).Decode(destino); err != nil {
		return fmt.Errorf("ler a resposta do Keycloak: %w", err)
	}
	return nil
}

func (c chaveRSA) abre() (*rsa.PublicKey, error) {
	modulo, errModulo := base64.RawURLEncoding.DecodeString(c.Modulo)
	publico, errPublico := base64.RawURLEncoding.DecodeString(c.Publico)
	if errModulo != nil || errPublico != nil || len(modulo) < 256 || len(publico) == 0 || len(publico) > 4 {
		return nil, fmt.Errorf("não é uma chave RSA de 2048 bits ou mais")
	}
	return &rsa.PublicKey{N: new(big.Int).SetBytes(modulo), E: int(new(big.Int).SetBytes(publico).Int64())}, nil
}
