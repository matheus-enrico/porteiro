package dados_test

import (
	"testing"
	"testing/fstest"

	"app/internal/dados"
	"app/internal/dados/bancoteste"
)

func TestRecusaBancoQueNaoResponde(t *testing.T) {
	for _, endereco := range []string{"endereço errado", "postgresql://ninguem@127.0.0.1:1/nada"} {
		if _, err := dados.Abrir(t.Context(), endereco); err == nil {
			t.Fatalf("esperava erro com %q", endereco)
		}
	}
}

func TestAplicaAsMigracoes(t *testing.T) {
	banco := bancoteste.Dono(t)
	pasta := fstest.MapFS{"99999_cria.sql": {Data: []byte("-- +goose Up\nCREATE TABLE criada (id INT);\n")}}

	if err := dados.Migrar(t.Context(), banco, pasta); err != nil {
		t.Fatal(err)
	}
	if _, err := banco.ExecContext(t.Context(), "INSERT INTO criada VALUES (1)"); err != nil {
		t.Fatal(err)
	}
}

func TestOBancoSoDeixaOProgramaLer(t *testing.T) {
	banco := bancoteste.Novo(t)

	for _, comando := range []string{
		"UPDATE pedidos SET valor = 1", "DELETE FROM pedidos", "TRUNCATE pedidos", "DROP TABLE pedidos",
		"INSERT INTO pedidos VALUES (1, 'entregue', '2026-12-02', 1)", "CREATE TABLE outra (id INT)",
	} {
		if _, err := banco.ExecContext(t.Context(), comando); err == nil {
			t.Errorf("o banco aceitou: %s", comando)
		}
	}
	var quantos int
	if err := banco.QueryRowContext(t.Context(), "SELECT count(*) FROM pedidos").Scan(&quantos); err != nil || quantos != 1300 {
		t.Fatalf("vieram %d pedidos, erro %v", quantos, err)
	}
}

// O avaliador do assistente gasta um pedido por repetição, a partir do 1001, e conta com valores acima do maior limite da loja.
func TestHaPedidosBastantesParaOAvaliador(t *testing.T) {
	var quantos int
	const consulta = "SELECT count(*) FROM pedidos WHERE numero BETWEEN 1001 AND 2000 AND valor > 1000"
	if err := bancoteste.Novo(t).QueryRowContext(t.Context(), consulta).Scan(&quantos); err != nil || quantos != 1000 {
		t.Fatalf("vieram %d pedidos, erro %v", quantos, err)
	}
}
