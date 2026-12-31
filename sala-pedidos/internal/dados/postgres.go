package dados

import (
	"context"
	"database/sql"
	"fmt"

	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/stdlib" // liga o PostgreSQL ao database/sql
	"github.com/pressly/goose/v3"
)

const (
	driver  = "pgx"
	dialeto = goose.DialectPostgres
)

// abrirSoParaLer entra no banco abrindo mão, em cada conexão, do poder de dono das tabelas.
func abrirSoParaLer(endereco string) (*sql.DB, error) {
	configuracao, err := pgx.ParseConfig(endereco)
	if err != nil {
		return nil, fmt.Errorf("ler o endereço do banco: %w", err)
	}
	return stdlib.OpenDB(*configuracao, stdlib.OptionAfterConnect(func(ctx context.Context, conexao *pgx.Conn) error {
		_, err := conexao.Exec(ctx, "SET ROLE porteiro_sala_pedidos")
		return err
	})), nil
}
