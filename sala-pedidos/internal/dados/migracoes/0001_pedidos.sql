-- A loja inventada: 300 pedidos, sem nenhum dado de cliente. Os citados no SPEC têm valor escolhido à mão.
-- +goose Up
CREATE TABLE pedidos (
    numero   bigint PRIMARY KEY,
    situacao text NOT NULL,
    data     date NOT NULL,
    valor    numeric(12, 2) NOT NULL CHECK (valor > 0)
);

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

-- O papel que o programa usa em cada conexão: só lê. Existe uma vez só no servidor, mesmo com vários bancos.
-- +goose StatementBegin
DO $$
BEGIN
    CREATE ROLE porteiro_sala_pedidos NOLOGIN;
EXCEPTION WHEN duplicate_object OR unique_violation THEN
    NULL;
END $$;
-- +goose StatementEnd
-- +goose StatementBegin
DO $$
BEGIN
    IF NOT pg_has_role(current_user, 'porteiro_sala_pedidos', 'MEMBER') THEN
        EXECUTE format('GRANT porteiro_sala_pedidos TO %I', current_user);
    END IF;
END $$;
-- +goose StatementEnd
GRANT USAGE ON SCHEMA public TO porteiro_sala_pedidos;
GRANT SELECT ON pedidos TO porteiro_sala_pedidos;

-- +goose Down
DROP TABLE pedidos;
