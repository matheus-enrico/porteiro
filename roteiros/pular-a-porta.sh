#!/usr/bin/env bash
# Quem tenta passar por fora da entrada é recusado, mesmo com um crachá que vale, e a auditoria vê a tentativa.
aqui=$(dirname "$0")
bruno="Authorization: Bearer $("$aqui/_cracha.sh" bruno claude-code)"
elisa="Authorization: Bearer $("$aqui/_cracha.sh" elisa painel)"
consulta='{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"consultar_pedido","arguments":{"pedido":"120"}}}'
codigo() { curl -s -o /dev/null -w '%{http_code}' -H 'Content-Type: application/json' "$@"; }

# Pela entrada funciona. Direto na central, o mesmo crachá não serve.
curl -s "$URL_ENTRADA/mcp" -H "$bruno" -H 'Content-Type: application/json' -H 'Accept: application/json, text/event-stream' -d "$consulta" | grep -q '480.00'
[ "$(codigo "$URL_CENTRAL/mcp" -H "$bruno" -d "$consulta")" = 403 ]
[ "$(codigo "$URL_CENTRAL/mcp" -H "$bruno" -H "X-Prova: ${bruno##* }" -d "$consulta")" = 403 ]
[ "$(codigo "$URL_CENTRAL/interno/regras" -H "$elisa")" = 403 ]
[ "$(codigo "$URL_CENTRAL/interno/recusas" -H "$elisa" -d '{}')" = 403 ]

# O modelo e a conta do gasto também não: nem com um crachá do assistente, porque falta a prova dele.
assistente="Authorization: Bearer $("$aqui/_cracha.sh" bruno assistente)"
pergunta='{"instrucoes":"x","conversa":[{"type":"user_input","content":[{"type":"text","text":"olá"}]}],"ferramentas":[]}'
for quem in "$bruno" "$elisa" "$assistente"; do
  [ "$(codigo "$URL_ENTRADA/modelo" -H "$quem" -d "$pergunta")" = 403 ]
  [ "$(codigo "$URL_ENTRADA/modelo" -H "$quem" -H "X-Prova: ${quem##* }" -d "$pergunta")" = 403 ]
  [ "$(codigo "$URL_CENTRAL/interno/gastos" -H "$quem" -d '{"id":"6d6b7a52-58c7-4c57-9c0f-3b8f4f1f6a11","modelo":"x","tokens":1}')" = 403 ]
done
[ "$(codigo "$URL_CENTRAL/interno/gastos/6d6b7a52-58c7-4c57-9c0f-3b8f4f1f6a11/acertar" -H "$elisa" -d '{}')" = 403 ]

carla="Authorization: Bearer $("$aqui/_cracha.sh" carla painel)"
curl -s "$URL_CENTRAL/api/historico?evento=negado" -H "$carla" | grep -q 'Chamada direta, sem passar pela entrada'
