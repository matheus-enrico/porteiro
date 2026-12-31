#!/usr/bin/env bash
# Uma conversa com um pouco de tudo, como Marta: consulta, reembolso feito, um que espera aprovação e um negado. Entra como ela.
set -euo pipefail
aqui=$(dirname "$0")
curl -sf -X POST "$URL_ASSISTENTE/conversa/limpar" -H "Authorization: Bearer $("$aqui/_cracha.sh" marta assistente)"
pedido=$("$aqui/_pedido.sh" 101 199)
for texto in "consulte o pedido 120" "reembolse 9000 € do pedido $pedido, motivo: veio trocado" "reembolse 300 € do pedido $pedido, motivo: veio partido" "e aquele reembolso?"; do
  "$aqui/_conversa.sh" marta "$texto" > /dev/null
done
"$aqui/_entrar.sh" marta
