#!/usr/bin/env bash
# Manda uma mensagem ao assistente, como Bruno, com o texto de $MARCA, e escreve o id dela.
set -euo pipefail
id=$(cat /proc/sys/kernel/random/uuid)
"$(dirname "$0")/_conversa.sh" bruno "Olá ${MARCA:-}" "$id" | jq -er '.id'
