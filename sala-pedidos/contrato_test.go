package main

import (
	"os"
	"testing"

	"app/internal/dados"
)

// Fala com a central de verdade: a chave que ela mostra tem de ser a que esta sala sabe ler. A prova assinada com ela quem
// testa é a própria central, nos testes de contrato dela.
func TestContratoAChaveDaCentral(t *testing.T) {
	chaves, err := dados.NovasChaves(os.Getenv("URL_CENTRAL")).Busca(t.Context())
	if err != nil {
		t.Fatal(err)
	}
	if len(chaves) != 1 {
		t.Fatalf("vieram %d chaves", len(chaves))
	}
	for nome, chave := range chaves {
		if nome == "" || chave == nil {
			t.Fatalf("a chave %q veio incompleta", nome)
		}
	}
}
