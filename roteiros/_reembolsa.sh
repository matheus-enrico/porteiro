#!/usr/bin/env bash
# Pede um reembolso pela IA e escreve o resultado: "concluído", "aguardando" ou a frase da recusa. Uso: _reembolsa.sh <pessoa> <pedido> <valor> [id] [motivo]
set -euo pipefail
pedido=$(jq -nc --arg pedido "$2" --arg valor "$3" --arg id "${4:-$(cat /proc/sys/kernel/random/uuid)}" --arg motivo "${5:-O produto chegou com defeito}" '$ARGS.named')
"$(dirname "$0")/_chama.sh" "$1" reembolsar_pedido "$pedido" | jq -r '.content[0].text | fromjson | if .resultado == "negado" then .mensagem else .resultado end'
