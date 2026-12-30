#!/bin/bash
# Um usuário e um banco para cada programa. O PostgreSQL roda isto uma vez só, quando nasce vazio.
set -euo pipefail

# Todo mundo pode entrar em todo banco, até alguém dizer que não.
psql -v ON_ERROR_STOP=1 -U postgres -c 'REVOKE ALL ON DATABASE postgres FROM PUBLIC' -c 'REVOKE ALL ON DATABASE template1 FROM PUBLIC'
for nome in central sala_pedidos sala_reembolsos; do
  # CREATEROLE porque a migração de cada um cria o papel com menos poder que o programa usa. Ele só manda nos papéis que criou, e o
  # segundo comando o deixa usar esses papéis.
  psql -v ON_ERROR_STOP=1 -U postgres -v nome="$nome" -v senha="$(< "/segredos/$nome")" <<'SQL'
CREATE ROLE :"nome" LOGIN CREATEROLE PASSWORD :'senha';
ALTER ROLE :"nome" SET createrole_self_grant = 'set';
CREATE DATABASE :"nome" OWNER :"nome";
REVOKE ALL ON DATABASE :"nome" FROM PUBLIC;
SQL
done
