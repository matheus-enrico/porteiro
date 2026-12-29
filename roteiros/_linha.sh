#!/usr/bin/env bash
# Faz uma linha no histórico com o texto de $MARCA e escreve o número dela.
set -euo pipefail
aqui=$(dirname "$0")
"$aqui/_reembolsa.sh" marta "$("$aqui/_pedido.sh")" 1.00 "$(cat /proc/sys/kernel/random/uuid)" "Defeito ${MARCA:-de exemplo}" > /dev/null
curl -s "$URL_CENTRAL/api/historico?pessoa=marta&evento=concluido&ferramenta=reembolsar_pedido" -H "Authorization: Bearer $("$aqui/_cracha.sh" carla painel)" | jq -r '.linhas[0].id'
