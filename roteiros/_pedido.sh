#!/usr/bin/env bash
# Escolhe ao acaso um pedido de pelo menos 400 €, para um roteiro não esbarrar no que outro já reembolsou. Escreve o número.
# Uso: _pedido.sh [de] [até]. Quem deixa solicitação aberta (_solicitacao.sh) ou 300 € num pedido usa de 101 a 199; historico.sh, de 200 a 219; resposta-perdida.sh, de 300 a 399;
# os outros, o resto. Num pedido que já tem 300 €, até um reembolso de 10 € espera aprovação.
# Consulta como ana, pelo Codex: as 60 chamadas por minuto da marta ficam para o que os roteiros provam.
set -euo pipefail
de=${1:-220} ate=${2:-299}
while :; do
  numero=$((RANDOM % (ate - de + 1) + de))
  achado=$("$(dirname "$0")/_chama.sh" ana consultar_pedido "{\"pedido\":\"$numero\"}" codex)
  valor=$(jq -r '.content[0].text | fromjson | .pedido.valor' <<< "$achado")
  if [ "${valor%.*}" -ge 400 ]; then echo "$numero"; exit 0; fi
done
