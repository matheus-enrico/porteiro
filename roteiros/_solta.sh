#!/usr/bin/env bash
# Desbloqueia o Rui, se ele estiver bloqueado. Só ele é bloqueado nos roteiros: bloquear outra pessoa, ou uma IA, pararia os outros.
set -euo pipefail
diego="Authorization: Bearer $("$(dirname "$0")/_cracha.sh" diego painel)"
id=$(curl -s "$URL_CENTRAL/api/bloqueios" -H "$diego" | jq -r '.bloqueios[] | select(.alvo == "rui") | .id')
[ -z "$id" ] || curl -sf -X POST "$URL_CENTRAL/api/bloqueios/$id/desbloquear" -H "$diego" -H 'Content-Type: application/json' -d '{"motivo":"Fim do exemplo"}'
