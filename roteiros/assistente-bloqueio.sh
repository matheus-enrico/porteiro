#!/usr/bin/env bash
# A segurança bloqueia quem está conversando com o assistente: a mensagem seguinte é recusada, nada é gasto nem pago, e a pessoa lê por quê.
aqui=$(dirname "$0")
"$aqui/_solta.sh" > /dev/null
"$aqui/_conversa.sh" rui "consulte o pedido 120" | jq -e '.feito[0].resultado == "concluído"' > /dev/null
carla="Authorization: Bearer $("$aqui/_cracha.sh" carla painel)"
gasto() { curl -sf "$URL_CENTRAL/api/gastos?dias=1&pessoa=rui" -H "$carla" | jq -c '[.linhas[] | [.tokens, .chamadas]]'; }
antes=$(gasto)

"$aqui/_bloqueio.sh" > /dev/null
"$aqui/_conversa.sh" rui "reembolse 10 € do pedido $("$aqui/_pedido.sh"), veio com defeito" |
  jq -e '.status == 403 and .motivo == "pessoa_bloqueada" and (.detail | contains("bloqueado"))' > /dev/null
[ "$(gasto)" = "$antes" ]
# A conversa que já existia também se fecha: nem lida, nem apagada, até desbloquear.
rui="Authorization: Bearer $("$aqui/_cracha.sh" rui assistente)"
[ "$(curl -s -o /dev/null -w '%{http_code}' "$URL_ASSISTENTE/conversa" -H "$rui")" = 403 ]
[ "$(curl -s -o /dev/null -w '%{http_code}' -X POST "$URL_ASSISTENTE/conversa/limpar" -H "$rui")" = 403 ]
"$aqui/_solta.sh" > /dev/null
curl -sf "$URL_ASSISTENTE/conversa" -H "$rui" | jq -e '.mensagens[-1].texto == "consulte o pedido 120"' > /dev/null
"$aqui/_conversa.sh" rui "consulte o pedido 120" | jq -e '.feito[0].resultado == "concluído"' > /dev/null
