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

	"app/internal/negocio"
)

const esperaDasChaves = time.Second

// Assistente mostra as chaves públicas com que ele assina as provas.
type Assistente struct {
	endereco string
	rede     *http.Client
}

// NovoAssistente recebe o endereço configurado. É o único lugar de onde uma chave dele é aceita.
func NovoAssistente(endereco string) Assistente {
	// Sem proxy: é conversa entre programas da casa.
	return Assistente{endereco: endereco, rede: &http.Client{Timeout: esperaDasChaves, Transport: &http.Transport{}}}
}

// Busca devolve as chaves de agora, pelo nome (kid).
func (a Assistente) Busca(ctx context.Context) (map[string]*ecdsa.PublicKey, error) {
	pedido, err := http.NewRequestWithContext(ctx, http.MethodGet, a.endereco+"/interno/chaves", nil)
	if err != nil {
		return nil, fmt.Errorf("buscar as chaves do assistente: %w", err)
	}
	resposta, err := a.rede.Do(pedido)
	if err != nil {
		return nil, fmt.Errorf("buscar as chaves do assistente: %w", err)
	}
	defer func() { _ = resposta.Body.Close() }()
	if resposta.StatusCode != http.StatusOK {
		return nil, fmt.Errorf("buscar as chaves do assistente: ele respondeu %d", resposta.StatusCode)
	}
	var lidas struct {
		Chaves []negocio.ChavePublica `json:"keys"`
	}
	if err := json.NewDecoder(io.LimitReader(resposta.Body, tamanhoDaLeitura)).Decode(&lidas); err != nil {
		return nil, fmt.Errorf("ler as chaves do assistente: %w", err)
	}
	chaves := map[string]*ecdsa.PublicKey{}
	for _, lida := range lidas.Chaves {
		chave, err := abreES256(lida)
		if err != nil {
			return nil, fmt.Errorf("ler a chave %q do assistente: %w", lida.Nome, err)
		}
		chaves[lida.Nome] = chave
	}
	return chaves, nil
}

func abreES256(c negocio.ChavePublica) (*ecdsa.PublicKey, error) {
	x, errX := base64.RawURLEncoding.DecodeString(c.X)
	y, errY := base64.RawURLEncoding.DecodeString(c.Y)
	if errX != nil || errY != nil || c.Tipo != "EC" || c.Curva != "P-256" {
		return nil, fmt.Errorf("não é uma chave EC P-256")
	}
	// O byte 4 diz "ponto inteiro". Quem confere se ele está mesmo na curva é a biblioteca.
	chave, err := ecdsa.ParseUncompressedPublicKey(elliptic.P256(), append(append([]byte{4}, x...), y...))
	if err != nil {
		return nil, fmt.Errorf("abrir a chave: %w", err)
	}
	return chave, nil
}
