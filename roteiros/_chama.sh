#!/usr/bin/env bash
# Chama uma ferramenta como a IA faria e escreve o resultado. Uso: _chama.sh <pessoa> <ferramenta> <argumentos em JSON> [ia]
set -euo pipefail
cracha=$("$(dirname "$0")/_cracha.sh" "$1" "${4:-claude-code}")
jq -nc --arg f "$2" --argjson a "$3" '{jsonrpc:"2.0",id:1,method:"tools/call",params:{name:$f,arguments:$a}}' |
  curl -s -m 20 "$URL_CENTRAL/mcp" -H "Authorization: Bearer $cracha" -H 'Content-Type: application/json' \
    -H 'Accept: application/json, text/event-stream' -H 'MCP-Protocol-Version: 2025-11-25' -d @- | jq -c 'if .result then .result.structuredContent // .result else .error end'
