#!/usr/bin/env bash
# Enche o histórico com um pouco de tudo e entra como Carla.
set -euo pipefail
aqui=$(dirname "$0")
pedido=$("$aqui/_pedido.sh" 101 199)
{
  for numero in "$pedido" 120 150 9999 12a; do "$aqui/_chama.sh" ana consultar_pedido "{\"pedido\":\"$numero\"}" codex; done
  for valor in 10.00 300.00; do "$aqui/_reembolsa.sh" marta "$pedido" $valor; done
  for _ in {1..12}; do "$aqui/_chama.sh" ana consultar_pedido '{"pedido":"120"}'; done
  curl -s -X POST "$URL_ENTRADA/mcp" -H 'Authorization: Bearer invalido'
} > /dev/null
"$aqui/_entrar.sh" carla
