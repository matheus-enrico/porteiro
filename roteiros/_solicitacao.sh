#!/usr/bin/env bash
# Deixa um reembolso aguardando aprovação, com o texto de $MARCA no motivo, e escreve o id da solicitação. Uso: _solicitacao.sh [valor] [pessoa]
set -euo pipefail
aqui=$(dirname "$0")
for _ in {1..15}; do # um pedido já muito reembolsado por outro roteiro recusa: tenta outro
  dados=$(jq -nc --arg p "$("$aqui/_pedido.sh" 101 199)" --arg v "${1:-201.00}" --arg i "$(cat /proc/sys/kernel/random/uuid)" --arg m "Vidro partido ${MARCA:-}" '{pedido:$p,valor:$v,motivo:$m,id:$i}')
  id=$("$aqui/_chama.sh" "${2:-marta}" reembolsar_pedido "$dados" | jq -r '.content[0].text | fromjson | .solicitacao // empty')
  if [ -n "$id" ]; then echo "$id"; exit 0; fi
done
exit 1
