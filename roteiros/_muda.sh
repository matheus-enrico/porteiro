#!/usr/bin/env bash
# Muda as regras de verdade: Bruno propõe e a Elisa aprova. Escreve o id da proposta. Uso: _muda.sh <filtro do jq> [motivo]
# Quem usa guarda as regras de antes e as põe de volta no fim: os outros roteiros contam com as da loja.
set -euo pipefail
aqui=$(dirname "$0")
id=$("$aqui/_propoe.sh" bruno "$@" | jq -er .id)
curl -sf -o /dev/null -X POST "$URL_CENTRAL/api/regras/propostas/$id/aprovar" -H "Authorization: Bearer $("$aqui/_cracha.sh" elisa painel)"
echo "$id"
