CREATE TABLE pedidos (
    numero   bigint PRIMARY KEY,
    situacao text NOT NULL,
    data     date NOT NULL,
    valor    numeric(12, 2) NOT NULL CHECK (valor > 0)
);

CREATE TABLE solicitacoes (
    id            uuid PRIMARY KEY,
    id_chamada    text NOT NULL,
    pedido        bigint NOT NULL REFERENCES pedidos,
    valor         numeric(12, 2) NOT NULL CHECK (valor > 0),
    motivo        text NOT NULL,
    pessoa        text NOT NULL,
    equipe        text NOT NULL,
    ia            text NOT NULL,
    situacao      text NOT NULL CHECK (situacao IN ('aguardando', 'aprovada', 'negada', 'vencida', 'cancelada', 'concluida')),
    criada_em     timestamptz NOT NULL,
    vence_em      timestamptz NOT NULL,
    resolvida_por text,
    UNIQUE (pessoa, id_chamada)
);
CREATE INDEX ON solicitacoes (pedido);

-- Os dois UNIQUE são a última defesa contra pagar duas vezes, se o código errar.
CREATE TABLE reembolsos (
    id             uuid PRIMARY KEY,
    pedido         bigint NOT NULL REFERENCES pedidos,
    valor          numeric(12, 2) NOT NULL CHECK (valor > 0),
    pessoa         text NOT NULL,
    id_chamada     text NOT NULL,
    solicitacao_id uuid UNIQUE REFERENCES solicitacoes,
    criado_em      timestamptz NOT NULL,
    UNIQUE (pessoa, id_chamada)
);
CREATE INDEX ON reembolsos (pedido);
CREATE INDEX ON reembolsos (pessoa, criado_em) WHERE solicitacao_id IS NULL;

CREATE TABLE bloqueios (
    id                    uuid PRIMARY KEY,
    tipo                  text NOT NULL CHECK (tipo IN ('pessoa', 'ia', 'ferramenta')),
    alvo                  text NOT NULL,
    motivo                text NOT NULL CHECK (motivo <> ''),
    bloqueado_por         text NOT NULL,
    bloqueado_em          timestamptz NOT NULL,
    desbloqueado_por      text,
    desbloqueado_em       timestamptz,
    motivo_do_desbloqueio text
);
CREATE UNIQUE INDEX bloqueio_ativo ON bloqueios (tipo, alvo) WHERE desbloqueado_em IS NULL;

-- Quem já apareceu, com o nome para mostrar. O login (pessoa) é a chave em todas as tabelas.
CREATE TABLE pessoas (
    pessoa text PRIMARY KEY,
    nome   text NOT NULL,
    equipe text
);

-- COLLATE "C": são códigos, e não textos para ordenar como gente. A comparação fica mais rápida.
CREATE TABLE historico (
    id             bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    chamada_id     uuid,
    solicitacao_id uuid,
    quando         timestamptz NOT NULL,
    pessoa         text COLLATE "C",
    equipe         text COLLATE "C",
    ia             text COLLATE "C",
    ferramenta     text COLLATE "C",
    parametros     jsonb NOT NULL DEFAULT '{}',
    evento         text COLLATE "C" NOT NULL CHECK (evento IN ('permitido', 'negado', 'aguardando', 'aprovado', 'vencido',
                                                  'cancelado', 'concluido', 'falhou', 'bloqueado', 'desbloqueado')),
    motivo         text,
    versao_regras  text NOT NULL,
    quantidade     integer NOT NULL DEFAULT 1 CHECK (quantidade > 0)
);
-- Um índice por filtro da tela, já na ordem em que ela mostra: a página sai sem ler o resto do ano.
CREATE INDEX ON historico (quando DESC, id DESC);
CREATE INDEX ON historico (pessoa, quando DESC, id DESC);
CREATE INDEX ON historico (ia, quando DESC, id DESC);
CREATE INDEX ON historico (ferramenta, quando DESC, id DESC);
CREATE INDEX ON historico (evento, quando DESC, id DESC);
CREATE INDEX ON historico (evento, ferramenta, quando DESC, id DESC);
CREATE INDEX ON historico (chamada_id);
CREATE INDEX ON historico (solicitacao_id) WHERE solicitacao_id IS NOT NULL;

CREATE FUNCTION historico_nao_muda() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'o histórico não pode ser alterado nem apagado';
END $$;
CREATE TRIGGER historico_nao_muda BEFORE UPDATE OR DELETE ON historico FOR EACH ROW EXECUTE FUNCTION historico_nao_muda();
CREATE TRIGGER historico_nao_some BEFORE TRUNCATE ON historico FOR EACH STATEMENT EXECUTE FUNCTION historico_nao_muda();

-- Recusas repetidas no mesmo minuto: contadas aqui, para um ataque não encher o histórico.
CREATE TABLE recusas_no_minuto (
    minuto     timestamptz NOT NULL,
    motivo     text NOT NULL,
    origem     text NOT NULL,
    pessoa     text,
    ia         text,
    quantidade integer NOT NULL,
    PRIMARY KEY (minuto, motivo, origem)
);

-- O papel que a central usa em cada conexão. Existe uma vez só no servidor, mesmo com vários bancos.
DO $$
BEGIN
    CREATE ROLE porteiro_central NOLOGIN;
EXCEPTION WHEN duplicate_object OR unique_violation THEN
    NULL;
END $$;
DO $$
BEGIN
    EXECUTE format('GRANT porteiro_central TO %I', current_user);
END $$;
GRANT USAGE ON SCHEMA public TO porteiro_central;
-- Travar a linha do pedido exige poder mudar alguma coluna dela.
GRANT SELECT, UPDATE (situacao) ON pedidos TO porteiro_central;
GRANT SELECT, INSERT, UPDATE (situacao, resolvida_por) ON solicitacoes TO porteiro_central;
GRANT SELECT, INSERT ON reembolsos TO porteiro_central;
GRANT SELECT, INSERT, UPDATE (desbloqueado_por, desbloqueado_em, motivo_do_desbloqueio) ON bloqueios TO porteiro_central;
GRANT SELECT, INSERT, UPDATE ON pessoas TO porteiro_central;
GRANT SELECT, INSERT ON historico TO porteiro_central;
GRANT SELECT, INSERT, UPDATE, DELETE ON recusas_no_minuto TO porteiro_central;
