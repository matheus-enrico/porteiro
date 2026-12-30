// Package bancoteste dá a cada teste um banco só dele, já com as migrações.
package bancoteste

import (
	"context"
	"crypto/rand"
	"database/sql"
	"os"
	"strings"
	"testing"

	"app/internal/dados"
)

// Novo cria o banco, entra nele como o programa entra, e o apaga no fim do teste.
func Novo(t *testing.T) *sql.DB {
	t.Helper()
	banco, err := dados.Abrir(t.Context(), criar(t))
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { _ = banco.Close() })
	return banco
}

// Dono cria um banco vazio e entra nele como dono das tabelas, com poder de criar e mudar.
func Dono(t *testing.T) *sql.DB {
	t.Helper()
	return abrir(t, criar(t))
}

func criar(t *testing.T) string {
	t.Helper()
	principal := os.Getenv("DATABASE_URL")
	if principal == "" {
		t.Fatal("sem DATABASE_URL: rode por scripts/rodar.sh ou scripts/verificar.sh")
	}
	geral := abrir(t, principal)
	nome := "t_" + strings.ToLower(rand.Text())
	if _, err := geral.ExecContext(t.Context(), "CREATE DATABASE "+nome); err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() {
		if _, err := geral.ExecContext(context.Background(), "DROP DATABASE "+nome); err != nil {
			t.Error(err)
		}
	})
	return trocarBanco(t, principal, nome)
}

func abrir(t *testing.T, endereco string) *sql.DB {
	t.Helper()
	banco, err := sql.Open("pgx", endereco)
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { _ = banco.Close() })
	return banco
}
