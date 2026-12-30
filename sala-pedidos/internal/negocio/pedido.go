// Package negocio tem as regras da sala: o que é um pedido e de quem ela aceita ordem.
package negocio

import "errors"

// ErrNaoEncontrado diz que o pedido não existe na loja.
var ErrNaoEncontrado = errors.New("pedido não encontrado")

// Pedido é a compra na loja. Data e valor já vêm escritos como saem: 2026-12-02 e 480.00.
type Pedido struct {
	Numero   int64
	Situacao string
	Data     string
	Valor    string
}
