#!/usr/bin/env bash
# Chama uma ferramenta como a IA faria e escreve o resultado. Uso: _chama.sh <pessoa> <ferramenta> <argumentos em JSON> [ia]
# Passou de 60 por minuto? Espera o que a entrada manda (Retry-After) e tenta de novo.
set -euo pipefail
cracha=$("$(dirname "$0")/_cracha.sh" "$1" "${4:-claude-code}")
jq -nc --arg f "$2" --argjson a "$3" '{jsonrpc:"2.0",id:1,method:"tools/call",params:{name:$f,arguments:$a}}' |
  curl -s -m 20 --retry 2 --retry-max-time 70 "$URL_ENTRADA/mcp" -H "Authorization: Bearer $cracha" -H 'Content-Type: application/json' \
    -H 'Accept: application/json, text/event-stream' -H 'MCP-Protocol-Version: 2025-11-25' -d @- | jq -c 'if .result then .result.structuredContent // .result else .error end'
