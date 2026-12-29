-- A loja inventada: 300 pedidos sem nenhum dado de cliente. Os citados no SPEC têm valor escolhido à mão.
INSERT INTO pedidos (numero, situacao, data, valor)
SELECT n,
       (ARRAY ['entregue', 'enviado', 'em preparação'])[1 + n % 3],
       DATE '2026-10-01' + n % 85,
       (210 + (n * 37) % 640)::numeric + 0.90
FROM generate_series(101, 400) AS n
WHERE n NOT IN (120, 150, 151);

INSERT INTO pedidos (numero, situacao, data, valor)
VALUES (120, 'entregue', '2026-12-02', 480.00),
       (150, 'entregue', '2026-12-05', 2400.00),
       (151, 'enviado', '2026-12-11', 3200.00);
