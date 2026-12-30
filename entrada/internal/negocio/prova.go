package negocio

import (
	"crypto/ecdsa"
	"crypto/elliptic"
	"crypto/rand"
	"crypto/sha256"
	"encoding/base64"
	"encoding/json"
	"fmt"
	"time"
)

const (
	validadeDaProva = 30 * time.Second
	coordenada      = 32 // bytes de cada número de um ponto da curva P-256, e de cada metade da assinatura
)

// Assinatura faz as provas da entrada. A chave nasce com o processo e nunca sai dele: não há senha para guardar.
type Assinatura struct {
	Agora func() time.Time

	chave *ecdsa.PrivateKey
	nome  string
}

// ChavePublica é uma chave em JWK. Com ela só se confere, não se assina.
type ChavePublica struct {
	Tipo      string `json:"kty"`
	Curva     string `json:"crv"`
	Uso       string `json:"use"`
	Algoritmo string `json:"alg"`
	Nome      string `json:"kid"`
	X         string `json:"x"`
	Y         string `json:"y"`
}

// NovaAssinatura cria a chave.
func NovaAssinatura() (*Assinatura, error) {
	chave, err := ecdsa.GenerateKey(elliptic.P256(), rand.Reader)
	if err != nil {
		return nil, fmt.Errorf("criar a chave das provas: %w", err)
	}
	return &Assinatura{Agora: time.Now, chave: chave, nome: novoID()}, nil
}

// Prova devolve um JWT ES256 que diz que quem chama é a entrada, e que só serve para este programa.
func (a *Assinatura) Prova(para string) (string, error) {
	topo, errTopo := json.Marshal(map[string]string{"alg": "ES256", "kid": a.nome})
	dados, errDados := json.Marshal(map[string]any{"iss": "entrada", "aud": para, "exp": a.Agora().Add(validadeDaProva).Unix()})
	if errTopo != nil || errDados != nil {
		return "", fmt.Errorf("escrever a prova: %w %w", errTopo, errDados)
	}
	texto := base64.RawURLEncoding.EncodeToString(topo) + "." + base64.RawURLEncoding.EncodeToString(dados)
	resumo := sha256.Sum256([]byte(texto))
	r, s, err := ecdsa.Sign(rand.Reader, a.chave, resumo[:])
	if err != nil {
		return "", fmt.Errorf("assinar a prova: %w", err)
	}
	assinatura := append(r.FillBytes(make([]byte, coordenada)), s.FillBytes(make([]byte, coordenada))...)
	return texto + "." + base64.RawURLEncoding.EncodeToString(assinatura), nil
}

// Publica devolve só a metade pública.
func (a *Assinatura) Publica() (ChavePublica, error) {
	ponto, err := a.chave.PublicKey.Bytes() // o byte 4, que diz "ponto inteiro", e depois X e Y
	if err != nil {
		return ChavePublica{}, fmt.Errorf("ler a chave pública: %w", err)
	}
	return ChavePublica{Tipo: "EC", Curva: "P-256", Uso: "sig", Algoritmo: "ES256", Nome: a.nome,
		X: base64.RawURLEncoding.EncodeToString(ponto[1 : 1+coordenada]), Y: base64.RawURLEncoding.EncodeToString(ponto[1+coordenada:])}, nil
}
