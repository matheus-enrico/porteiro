-- Cada envio da entrada vale uma vez. Se a resposta se perde, ela manda de novo com o mesmo id.
CREATE TABLE envios_de_recusas (
    id          uuid PRIMARY KEY,
    recebido_em timestamptz NOT NULL
);
CREATE INDEX ON envios_de_recusas (recebido_em);

GRANT SELECT, INSERT, DELETE ON envios_de_recusas TO porteiro_central;
