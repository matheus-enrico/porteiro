-- As regras que já valeram. Vale a de maior número. Só entra linha nova: quem muda as regras segura a trava das ações sozinho.
CREATE TABLE versoes_das_regras (
    numero       bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    resumo       text NOT NULL,
    conteudo     text NOT NULL,
    origem       text NOT NULL CHECK (origem IN ('arquivo', 'tela')),
    proposta_id  uuid UNIQUE,
    proposta_por text,
    aprovada_por text,
    motivo       text NOT NULL,
    mudancas     jsonb NOT NULL,
    desde        timestamptz NOT NULL,
    -- A última defesa, se o código errar: pela tela, sempre duas pessoas diferentes.
    CONSTRAINT tela_pede_duas_pessoas CHECK (origem = 'arquivo' OR (proposta_id IS NOT NULL AND proposta_por IS NOT NULL
                                             AND aprovada_por IS NOT NULL AND proposta_por <> aprovada_por))
);

CREATE FUNCTION versao_nao_muda() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'uma versão das regras não pode ser alterada nem apagada';
END $$;
CREATE TRIGGER versao_nao_muda BEFORE UPDATE OR DELETE ON versoes_das_regras FOR EACH ROW EXECUTE FUNCTION versao_nao_muda();
CREATE TRIGGER versao_nao_some BEFORE TRUNCATE ON versoes_das_regras FOR EACH STATEMENT EXECUTE FUNCTION versao_nao_muda();

CREATE TABLE propostas_de_regras (
    id            uuid PRIMARY KEY,
    partida       bigint NOT NULL REFERENCES versoes_das_regras,
    conteudo      text NOT NULL,
    mudancas      jsonb NOT NULL,
    motivo        text NOT NULL CHECK (motivo <> ''),
    pessoa        text NOT NULL,
    equipe        text NOT NULL,
    situacao      text NOT NULL CHECK (situacao IN ('aguardando', 'aprovada', 'negada', 'cancelada')),
    criada_em     timestamptz NOT NULL,
    resolvida_por text,
    resolvida_em  timestamptz,
    resposta      text,
    CHECK ((situacao = 'aguardando') = (resolvida_em IS NULL)),
    CONSTRAINT ninguem_aprova_a_propria CHECK (situacao <> 'aprovada' OR (resolvida_por IS NOT NULL AND resolvida_por <> pessoa))
);
-- Só uma aberta por vez, mesmo que duas pessoas proponham no mesmo instante.
CREATE UNIQUE INDEX uma_proposta_aberta ON propostas_de_regras ((true)) WHERE situacao = 'aguardando';

ALTER TABLE historico DROP CONSTRAINT historico_evento_check;
ALTER TABLE historico ADD CONSTRAINT historico_evento_check CHECK (evento IN ('permitido', 'negado', 'aguardando', 'aprovado', 'vencido', 'cancelado',
    'concluido', 'falhou', 'bloqueado', 'desbloqueado', 'regras_propostas', 'regras_mudadas', 'regras_negadas', 'regras_canceladas'));
-- O que muda nas regras, só nos eventos delas.
ALTER TABLE historico ADD COLUMN mudancas jsonb;

GRANT SELECT, INSERT ON versoes_das_regras TO porteiro_central;
GRANT SELECT, INSERT, UPDATE (situacao, resolvida_por, resolvida_em, resposta) ON propostas_de_regras TO porteiro_central;
