#!/usr/bin/env bash
# As regras mudam com a pessoa trabalhando: ela perde a tela, o assistente ou o que faltava do teto na chamada seguinte, sem gastar mais nada.
source "$(dirname "$0")/_regras.sh"
carla=$(painel carla) ana=$(painel ana)
codigo() { curl -s -o /dev/null -w '%{http_code}' "$URL_CENTRAL$1" -H "$2"; }
gasto() { curl -s "$URL_CENTRAL/api/gastos?dias=1&pessoa=ana" -H "$carla" | jq '[.linhas[].tokens] | add // 0'; }
pergunta() { "$aqui/_conversa.sh" ana "consulte o pedido 120"; }

[ "$(codigo /api/historico "$carla")" = 200 ]
pergunta > /dev/null
usado=$(gasto)
[ "$usado" -gt 0 ]

# Sem a tela do assistente, a Ana ainda pode consultar pelas outras IAs, mas o modelo não é chamado.
"$aqui/_muda.sh" '.telas.assistente = ["gerencia"] | .telas.historico = ["seguranca"]' > /dev/null
[ "$(codigo /api/historico "$carla")" = 403 ]
pergunta > /dev/null
[ "$(gasto)" = "$usado" ]
[ "$("$aqui/_chama.sh" ana consultar_pedido '{"pedido":"120"}' codex | jq -r '.content[0].text | fromjson | .resultado')" = concluído ]

# Com o teto abaixo do que ela já gastou, também não, e a tela mostra os dois.
"$aqui/_muda.sh" "$antes | .gastos.tokens_por_pessoa_por_dia = 1" > /dev/null
pergunta > /dev/null
[ "$(gasto)" = "$usado" ]
[ "$(curl -s "$URL_CENTRAL/api/gastos/hoje" -H "$ana" | jq -c '[.tokens, .teto]')" = "[$usado,1]" ]
