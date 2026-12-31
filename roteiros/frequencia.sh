#!/usr/bin/env bash
# Uma IA que dispara é freada: a 61ª chamada do minuto recebe 429, diz quanto esperar, e a Carla vê a recusa no histórico.
aqui=$(dirname "$0")
# Bia, porque ninguém mais a usa pela IA: as 60 chamadas dela não fazem falta a outro roteiro.
bia="Authorization: Bearer $("$aqui/_cracha.sh" bia claude-code)"
consulta='{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"consultar_pedido","arguments":{"pedido":"120"}}}'
chama() { curl -s -H "$bia" -H 'Content-Type: application/json' -H 'Accept: application/json, text/event-stream' -d "$consulta" "$URL_ENTRADA/mcp" "$@"; }

codigos=$(for _ in {1..61}; do chama -o /dev/null -w '%{http_code}\n'; done | sort | uniq -c | awk '{print $2 "x" $1}' | paste -sd' ' -)
[ "$codigos" = '200x60 429x1' ]
demais=$(chama -D - -o /dev/null)
grep -qi '^Retry-After: [0-9]' <<< "$demais"

carla="Authorization: Bearer $("$aqui/_cracha.sh" carla painel)"
for _ in {1..25}; do
  achadas=$(curl -s "$URL_CENTRAL/api/historico?pessoa=bia&evento=negado" -H "$carla" | jq '[.linhas[] | select(.motivo | startswith("Chamadas demais em um minuto"))] | length')
  [ "$achadas" = 0 ] || exit 0
  sleep 0.2
done
echo 'a recusa não apareceu no histórico em 5 segundos'; exit 1
