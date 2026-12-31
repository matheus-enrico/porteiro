package dados

import (
	"context"
	"database/sql"
	"errors"
	"fmt"
	"time"

	"app/internal/negocio"
)

// A central desiste em 1,5 segundo: depois disso, ninguém mais espera a resposta.
const esperaDoBanco = time.Second

// Pedidos lê os pedidos da loja.
type Pedidos struct {
	Banco *sql.DB
}

// Busca devolve o pedido, ou negocio.ErrNaoEncontrado.
func (p Pedidos) Busca(ctx context.Context, numero int64) (negocio.Pedido, error) {
	ctx, cancela := context.WithTimeout(ctx, esperaDoBanco)
	defer cancela()
	achado := negocio.Pedido{Numero: numero}
	err := p.Banco.QueryRowContext(ctx, "SELECT situacao, to_char(data, 'YYYY-MM-DD'), valor::text FROM pedidos WHERE numero = $1", numero).
		Scan(&achado.Situacao, &achado.Data, &achado.Valor)
	if errors.Is(err, sql.ErrNoRows) {
		return negocio.Pedido{}, negocio.ErrNaoEncontrado
	}
	if err != nil {
		return negocio.Pedido{}, fmt.Errorf("ler o pedido: %w", err)
	}
	return achado, nil
}
