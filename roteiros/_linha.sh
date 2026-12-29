#!/usr/bin/env bash
# Faz uma linha no histórico com o texto de $MARCA e escreve o número dela.
set -euo pipefail
aqui=$(dirname "$0")
defeito="Defeito ${MARCA:-de exemplo}"
"$aqui/_reembolsa.sh" marta "$("$aqui/_pedido.sh")" 1.00 "$(cat /proc/sys/kernel/random/uuid)" "$defeito" > /dev/null
curl -s "$URL_CENTRAL/api/historico?pessoa=marta&ferramenta=reembolsar_pedido" -H "Authorization: Bearer $("$aqui/_cracha.sh" carla painel)" | jq -r --arg d "$defeito" '[.linhas[] | select(.parametros.motivo == $d)][0].id'
