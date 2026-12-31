#!/usr/bin/env bash
# Manda uma mensagem ao assistente e escreve o que ele respondeu, em JSON. Uso: _conversa.sh <pessoa> <texto> [id da mensagem]
# Passou de 60 perguntas por minuto? Espera e manda de novo, com outro id.
set -euo pipefail
cracha=$("$(dirname "$0")/_cracha.sh" "$1" assistente)
while :; do
  veio=$(jq -nc --arg id "${3:-$(cat /proc/sys/kernel/random/uuid)}" --arg texto "$2" '$ARGS.named' |
    curl -s -m 65 "$URL_ASSISTENTE/conversa/mensagens" -H "Authorization: Bearer $cracha" -H 'Content-Type: application/json' -d @-)
  [ -z "${3:-}" ] && [ "$(jq -r '.motivo == "frequencia" or (.mensagem.aviso.tipo == "frequencia" and .mensagem.feito == [])' <<< "$veio")" = true ] || break
  sleep 10
done
jq -c 'if .mensagem then .mensagem + {demonstracao} else . end' <<< "$veio"
