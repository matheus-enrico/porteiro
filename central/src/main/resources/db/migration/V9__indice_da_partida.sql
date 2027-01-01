-- Achar as propostas que partiram de uma versão, sem ler a tabela inteira.
create index propostas_de_regras_partida on propostas_de_regras (partida);
