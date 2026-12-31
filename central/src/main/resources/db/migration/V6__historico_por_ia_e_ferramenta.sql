-- O filtro de IA com ferramenta lia a IA inteira para achar poucas linhas. Aqui o caminho é direto, como o de evento com ferramenta.
CREATE INDEX historico_ia_ferramenta_quando_id_idx ON historico (ia, ferramenta, quando DESC, id DESC);
-- Cada ferramenta é de poucas IAs. Sem saber disso, o banco espera muitas linhas de um par raro e não usa o índice.
CREATE STATISTICS historico_ia_com_ferramenta (mcv, dependencies) ON ia, ferramenta FROM historico;
ANALYZE historico;
