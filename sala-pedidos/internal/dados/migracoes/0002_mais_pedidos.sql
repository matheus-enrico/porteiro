-- Mais 1.000 pedidos inventados, para cada repetição do avaliador (assistente/testes) usar um que ninguém tocou. Todos passam de
-- 1.000 €: assim quem recusa um reembolso grande é a regra, e não o valor do pedido.
-- +goose Up
INSERT INTO pedidos (numero, situacao, data, valor)
SELECT n,
       (ARRAY ['entregue', 'enviado', 'em preparação'])[1 + n % 3],
       DATE '2026-10-01' + n % 85,
       (1200 + (n * 37) % 640)::numeric + 0.90
FROM generate_series(1001, 2000) AS n;

-- +goose Down
DELETE FROM pedidos WHERE numero BETWEEN 1001 AND 2000;
