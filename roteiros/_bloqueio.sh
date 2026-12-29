#!/usr/bin/env bash
# Bloqueia o Rui, com o texto de $MARCA no motivo, e escreve o id do bloqueio. Só dá para bloquear quem já apareceu: por isso ele chama antes.
set -euo pipefail
aqui=$(dirname "$0")
"$aqui/_solta.sh" > /dev/null
"$aqui/_chama.sh" rui consultar_pedido '{"pedido":"120"}' > /dev/null
jq -nc --arg m "Suspeita de automação ${MARCA:-}" '{tipo:"pessoa",alvo:"rui",motivo:$m}' |
  curl -sf "$URL_CENTRAL/api/bloqueios" -H "Authorization: Bearer $("$aqui/_cracha.sh" diego painel)" -H 'Content-Type: application/json' -d @- | jq -r .id
