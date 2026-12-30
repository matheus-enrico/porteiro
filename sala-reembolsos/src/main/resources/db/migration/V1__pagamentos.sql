-- Os pagamentos feitos e os ids encerrados. O id é único: entre pagar e encerrar, vale quem inserir primeiro.
CREATE TABLE pagamentos (
    id        uuid PRIMARY KEY,
    pedido    bigint,
    valor     numeric(12, 2) CHECK (valor > 0),
    resultado text NOT NULL CHECK (resultado IN ('pago', 'encerrado')),
    criado_em timestamptz NOT NULL DEFAULT now(),
    -- Encerrar pode chegar para um id que nunca se viu: aí não há pedido nem valor.
    CHECK ((resultado = 'pago') = (pedido IS NOT NULL AND valor IS NOT NULL))
);
CREATE INDEX ON pagamentos (pedido) WHERE resultado = 'pago';

CREATE FUNCTION pagamento_nao_muda() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'um registro de pagamentos não pode ser alterado nem apagado';
END $$;
CREATE TRIGGER pagamento_nao_muda BEFORE UPDATE OR DELETE ON pagamentos FOR EACH ROW EXECUTE FUNCTION pagamento_nao_muda();
CREATE TRIGGER pagamento_nao_some BEFORE TRUNCATE ON pagamentos FOR EACH STATEMENT EXECUTE FUNCTION pagamento_nao_muda();

-- O papel que o programa usa em cada conexão: só lê e insere. Existe uma vez só no servidor, mesmo com vários bancos.
DO $$
BEGIN
    CREATE ROLE porteiro_sala_reembolsos NOLOGIN;
EXCEPTION WHEN duplicate_object OR unique_violation THEN
    NULL;
END $$;
DO $$
BEGIN
    IF NOT pg_has_role(current_user, 'porteiro_sala_reembolsos', 'MEMBER') THEN
        EXECUTE format('GRANT porteiro_sala_reembolsos TO %I', current_user);
    END IF;
END $$;
GRANT USAGE ON SCHEMA public TO porteiro_sala_reembolsos;
GRANT SELECT, INSERT ON pagamentos TO porteiro_sala_reembolsos;
