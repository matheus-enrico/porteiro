-- O que quem aprova precisa ver: por que a solicitação não foi paga direto, e quando foi encerrada.
ALTER TABLE solicitacoes ADD COLUMN porque text NOT NULL DEFAULT 'Precisa de aprovação';
ALTER TABLE solicitacoes ADD COLUMN resolvida_em timestamptz;
GRANT UPDATE (resolvida_em) ON solicitacoes TO porteiro_central;

-- A tela: as abertas (o prazo ainda não chegou) e as encerradas há pouco. Vencida se encerra no prazo.
CREATE INDEX ON solicitacoes ((coalesce(resolvida_em, vence_em)));
-- A rotina que marca as vencidas.
CREATE INDEX ON solicitacoes (vence_em) WHERE situacao = 'aguardando';
