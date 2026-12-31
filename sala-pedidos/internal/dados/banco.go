// Package dados guarda e busca as informações no banco.
package dados

import (
	"context"
	"database/sql"
	"embed"
	"errors"
	"fmt"
	"io/fs"
	"time"

	"github.com/pressly/goose/v3"
)

//go:embed all:migracoes
var arquivos embed.FS

// Abrir aplica as migrações que faltam, como dono das tabelas, e entra no banco com o papel que só lê.
func Abrir(ctx context.Context, endereco string) (*sql.DB, error) {
	if err := migrarComoDono(ctx, endereco); err != nil {
		return nil, err
	}
	banco, err := abrirSoParaLer(endereco)
	if err != nil {
		return nil, err
	}
	// O padrão do Go guarda só 2 conexões e não tem limite: com gente ao mesmo tempo, ele abre e fecha uma a cada consulta.
	banco.SetMaxOpenConns(20)
	banco.SetMaxIdleConns(20)
	banco.SetConnMaxIdleTime(5 * time.Minute)
	return banco, nil
}

func migrarComoDono(ctx context.Context, endereco string) error {
	dono, err := sql.Open(driver, endereco)
	if err != nil {
		return fmt.Errorf("abrir o banco: %w", err)
	}
	pasta, err := fs.Sub(arquivos, "migracoes")
	if err == nil {
		err = Migrar(ctx, dono, pasta)
	}
	if err != nil {
		return errors.Join(fmt.Errorf("aplicar as migrações: %w", err), dono.Close())
	}
	return dono.Close()
}

// Migrar aplica os arquivos da pasta que ainda não foram aplicados, em ordem.
func Migrar(ctx context.Context, banco *sql.DB, pasta fs.FS) error {
	provedor, err := goose.NewProvider(dialeto, banco, pasta)
	if errors.Is(err, goose.ErrNoMigrations) {
		return banco.PingContext(ctx)
	}
	if err == nil {
		_, err = provedor.Up(ctx)
	}
	return err
}
