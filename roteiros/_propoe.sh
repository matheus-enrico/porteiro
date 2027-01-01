#!/usr/bin/env bash
# Propõe uma mudança das regras pelo painel e escreve a resposta da central. Uso: _propoe.sh <pessoa> <filtro do jq sobre as regras> [motivo]
# Só cabe uma proposta aberta: a que outro roteiro deixou é negada antes, por quem não a fez.
set -euo pipefail
aqui=$(dirname "$0")
dela="Authorization: Bearer $("$aqui/_cracha.sh" "$1" painel)"
agora=$(curl -sf "$URL_CENTRAL/api/regras" -H "$dela")
if aberta=$(jq -er '.proposta.id' <<< "$agora"); then
  outra=elisa
  [ "$(jq -r .proposta.pessoa <<< "$agora")" != elisa ] || outra=diego
  curl -sf -o /dev/null -X POST "$URL_CENTRAL/api/regras/propostas/$aberta/negar" -H "Authorization: Bearer $("$aqui/_cracha.sh" $outra painel)"
fi
jq -c --arg m "${3:-Mudança de exemplo ${MARCA:-}}" "{partida: .versao.numero, regras: (.regras | $2), motivo: \$m}" <<< "$agora" |
  curl -s "$URL_CENTRAL/api/regras/propostas" -H "$dela" -H 'Content-Type: application/json' -d @-
