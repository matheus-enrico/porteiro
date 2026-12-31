#!/usr/bin/env bash
# Cada conversa com o assistente entra na conta de tokens do dia, e a auditoria e a gerência veem quanto cada pessoa gastou.
aqui=$(dirname "$0")
ana="Authorization: Bearer $("$aqui/_cracha.sh" ana painel)"
hoje() { curl -sf "$URL_CENTRAL/api/gastos/hoje" -H "$ana" | jq -e .tokens; }
antes=$(hoje)
"$aqui/_conversa.sh" ana "olá" | jq -e '.resposta | contains("entendo três pedidos")' > /dev/null
depois=$(hoje)
[ "$depois" -gt "$antes" ]

for pessoa in carla bruno; do
  curl -sf "$URL_CENTRAL/api/gastos?dias=1&pessoa=ana" -H "Authorization: Bearer $("$aqui/_cracha.sh" $pessoa painel)" |
    jq -e --argjson t "$depois" '.teto == 100000 and (.linhas | length == 1 and (.[0] | .nome == "Ana Prado" and .tokens == $t and .chamadas > 0 and (.estimado | not)))' > /dev/null
done
[ "$(curl -s -o /dev/null -w '%{http_code}' "$URL_CENTRAL/api/gastos" -H "$ana")" = 403 ]
