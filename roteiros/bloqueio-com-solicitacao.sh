#!/usr/bin/env bash
# A segurança bloqueia quem pediu um reembolso, e a direção, com a tela aberta desde antes, clica em aprovar: nada é pago, e ela lê por quê.
aqui=$(dirname "$0")
source "$aqui/_navega.sh" cruzado

"$aqui/_solta.sh" > /dev/null
id=$("$aqui/_solicitacao.sh" 216.00 rui)
entra elisa
vejo 'Elisa Duarte, direção'
n eval "() => Boolean(document.getElementById('s-$id'))" | grep -qx true

"$aqui/_bloqueio.sh" > /dev/null
n click "#s-$id .bt-sim" > /dev/null
vejo 'foi cancelada'

carla="Authorization: Bearer $("$aqui/_cracha.sh" carla painel)"
linhas=$(curl -s "$URL_CENTRAL/api/historico?pessoa=rui&ferramenta=reembolsar_pedido" -H "$carla" | jq -c --arg s "$id" '[.linhas[] | select(.solicitacao == $s) | .evento]')
[ "$linhas" = '["cancelado","aguardando"]' ]
"$aqui/_solta.sh" > /dev/null
