#!/usr/bin/env bash
# A resposta se perde depois do pagamento, a IA repete com o mesmo id, e o cliente recebe uma vez só.
aqui=$(dirname "$0")
pedido=$("$aqui/_pedido.sh" 300 399)
id=$(cat /proc/sys/kernel/random/uuid)

# Desliga antes de ouvir a resposta: a central pode ou não ter pagado, e a IA não sabe.
cracha=$("$aqui/_cracha.sh" marta claude-code)
jq -nc --arg p "$pedido" --arg id "$id" '{jsonrpc:"2.0",id:1,method:"tools/call",params:{name:"reembolsar_pedido",arguments:{pedido:$p,valor:"10.00",motivo:"Resposta perdida",id:$id}}}' |
  curl -s -m 0.02 -o /dev/null "$URL_ENTRADA/mcp" -H "Authorization: Bearer $cracha" -H 'Content-Type: application/json' \
    -H 'Accept: application/json, text/event-stream' -d @- || true

for _ in 1 2; do [ "$("$aqui/_reembolsa.sh" marta "$pedido" 10.00 "$id" 'Resposta perdida')" = 'concluído' ]; done
"$aqui/_reembolsa.sh" marta "$pedido" 11.00 "$id" 'Resposta perdida' | grep -q 'id'

pagos=$(curl -s "$URL_CENTRAL/api/historico?pessoa=marta&evento=concluido" -H "Authorization: Bearer $("$aqui/_cracha.sh" carla painel)" |
  jq --arg id "$id" '[.linhas[] | select(.parametros.id == $id and .motivo == "Pago uma vez")] | length')
[ "$pagos" = 1 ]
