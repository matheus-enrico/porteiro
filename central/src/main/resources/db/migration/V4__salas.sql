-- A execução saiu da central: os pedidos são da sala-pedidos, e quem paga é a sala-reembolsos. Aqui fica o que se mandou pagar.
CREATE TABLE pagamentos (
    id              uuid PRIMARY KEY,
    pedido          bigint NOT NULL,
    valor           numeric(12, 2) NOT NULL CHECK (valor > 0),
    -- Como a sala-pedidos disse na decisão. A segunda defesa da sala-reembolsos confere com ele, e a repetição o reaproveita.
    valor_do_pedido numeric(12, 2) NOT NULL,
    pessoa          text NOT NULL,
    equipe          text NOT NULL,
    ia              text NOT NULL,
    motivo          text NOT NULL,
    id_chamada      text NOT NULL,
    solicitacao_id  uuid REFERENCES solicitacoes,
    situacao        text NOT NULL CHECK (situacao IN ('em_andamento', 'pago', 'nao_pago')),
    criado_em       timestamptz NOT NULL,
    resolvido_em    timestamptz,
    CHECK ((situacao = 'em_andamento') = (resolvido_em IS NULL))
);
-- A última defesa contra pagar duas vezes, se o código errar: nunca dois em andamento ou pagos para a mesma chamada ou solicitação.
CREATE UNIQUE INDEX pagamento_da_chamada ON pagamentos (pessoa, id_chamada) WHERE situacao <> 'nao_pago';
CREATE UNIQUE INDEX pagamento_da_solicitacao ON pagamentos (solicitacao_id) WHERE situacao <> 'nao_pago';
CREATE INDEX ON pagamentos (pessoa, id_chamada, criado_em DESC);
CREATE INDEX ON pagamentos (solicitacao_id);
CREATE INDEX ON pagamentos (pedido) WHERE situacao <> 'nao_pago';
CREATE INDEX ON pagamentos (pessoa, criado_em) WHERE situacao <> 'nao_pago' AND solicitacao_id IS NULL;
CREATE INDEX ON pagamentos (criado_em) WHERE situacao = 'em_andamento';

ALTER TABLE solicitacoes ADD COLUMN valor_do_pedido numeric(12, 2);
UPDATE solicitacoes s SET valor_do_pedido = p.valor FROM pedidos p WHERE p.numero = s.pedido;
ALTER TABLE solicitacoes ALTER COLUMN valor_do_pedido SET NOT NULL;

-- O que já foi pago continua contando nos limites, e a repetição da chamada continua sem pagar de novo.
INSERT INTO pagamentos (id, pedido, valor, valor_do_pedido, pessoa, equipe, ia, motivo, id_chamada, solicitacao_id, situacao, criado_em, resolvido_em)
SELECT r.id, r.pedido, r.valor, p.valor, r.pessoa, coalesce(s.equipe, ''), coalesce(s.ia, ''), coalesce(s.motivo, ''), r.id_chamada, r.solicitacao_id,
       'pago', r.criado_em, r.criado_em
FROM reembolsos r JOIN pedidos p ON p.numero = r.pedido LEFT JOIN solicitacoes s ON s.id = r.solicitacao_id;

DROP TABLE reembolsos;
ALTER TABLE solicitacoes DROP CONSTRAINT solicitacoes_pedido_fkey;
DROP TABLE pedidos;

ALTER TABLE historico ADD COLUMN pagamento_id uuid;
CREATE INDEX ON historico (pagamento_id) WHERE pagamento_id IS NOT NULL;

GRANT SELECT, INSERT, UPDATE (situacao, resolvido_em) ON pagamentos TO porteiro_central;
