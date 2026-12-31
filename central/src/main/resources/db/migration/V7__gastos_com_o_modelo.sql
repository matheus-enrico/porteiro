-- O que cada pessoa gasta com o modelo do assistente. Só números: a conversa não passa por aqui.
-- A soma do dia segura o teto e é o que a tela lê. Somar as chamadas a cada reserva ficaria mais lento ao longo do dia.
CREATE TABLE gastos_do_dia (
    pessoa     text COLLATE "C" NOT NULL,
    dia        date NOT NULL,
    tokens     bigint NOT NULL CHECK (tokens >= 0),
    chamadas   integer NOT NULL CHECK (chamadas >= 0),
    sem_acerto integer NOT NULL CHECK (sem_acerto >= 0),
    PRIMARY KEY (pessoa, dia)
);
-- A ordem em que a tela mostra. Com o filtro de pessoa, a chave primária já serve.
CREATE INDEX ON gastos_do_dia (dia DESC, pessoa);

CREATE TABLE gastos (
    id             uuid PRIMARY KEY,
    pessoa         text NOT NULL,
    dia            date NOT NULL,
    ia             text NOT NULL,
    modelo         text NOT NULL,
    reservados     integer NOT NULL CHECK (reservados > 0),
    tokens_entrada integer CHECK (tokens_entrada >= 0),
    tokens_saida   integer CHECK (tokens_saida >= 0),
    total          integer CHECK (total >= 0),
    situacao       text NOT NULL CHECK (situacao IN ('reservado', 'acertado')),
    criado_em      timestamptz NOT NULL,
    acertado_em    timestamptz,
    CHECK ((situacao = 'acertado') = (total IS NOT NULL AND acertado_em IS NOT NULL))
);

GRANT SELECT, INSERT, UPDATE ON gastos_do_dia TO porteiro_central;
GRANT SELECT, INSERT, UPDATE (tokens_entrada, tokens_saida, total, situacao, acertado_em) ON gastos TO porteiro_central;
