#!/usr/bin/env bash
# No painel, a segurança bloqueia uma pessoa na hora, com motivo, e desbloqueia depois.
aqui=$(dirname "$0")
source "$aqui/_navega.sh" bloquear
resposta() { "$aqui/_chama.sh" rui "$@" | jq -r '.content[0].text | fromjson | if .resultado == "negado" then .mensagem else .resultado end'; }

"$aqui/_solta.sh" > /dev/null
aberta=$("$aqui/_solicitacao.sh" 214.00 rui)

entra diego
vejo 'Diego Nunes, segurança'
vejo 'Bloquear agora'
n fill '#alvo' rui > /dev/null
vejo 'gerência'
n press Enter > /dev/null
n click '.bt-bloquear' > /dev/null
vejo 'Escreva o motivo'
[ "$(resposta consultar_pedido '{"pedido":"120"}')" = 'concluído' ]

n fill '#motivo' 'Suspeita de automação' > /dev/null
n click '.bt-bloquear' > /dev/null
vejo 'Bloqueio de Rui Teles feito.'
vejo 'Por Diego Nunes, hoje às'
resposta consultar_pedido '{"pedido":"120"}' | grep -q 'você está bloqueado pela segurança'
grep -q 'Acesso bloqueado' <<< "$(curl -s "$URL_PAINEL/" -H "$("$aqui/_entrar.sh" rui | grep '^Cookie: ')")"

n click 'li:has-text("Rui Teles") summary' > /dev/null
n fill 'li:has-text("Rui Teles") input' 'Era engano' > /dev/null
n click 'li:has-text("Rui Teles") button' > /dev/null
vejo 'Desbloqueio feito.'
[ "$(resposta consultar_pedido '{"pedido":"120"}')" = 'concluído' ]
[ "$(resposta ver_solicitacao "{\"solicitacao\":\"$aberta\"}")" = 'cancelada' ]
