#!/usr/bin/env bash
# Escolhe ao acaso um pedido de pelo menos 400 €, para um roteiro não esbarrar no que outro já reembolsou. Escreve o número.
# Consulta como ana, pelo Codex: as 60 chamadas por minuto da marta ficam para o que os roteiros provam.
set -euo pipefail
while :; do
  numero=$((RANDOM % 240 + 160))
  achado=$("$(dirname "$0")/_chama.sh" ana consultar_pedido "{\"pedido\":\"$numero\"}" codex)
  valor=$(jq -r '.content[0].text | fromjson | .pedido.valor' <<< "$achado")
  if [ "${valor%.*}" -ge 400 ]; then echo "$numero"; exit 0; fi
done
