#!/usr/bin/env bash
# A segurança bloqueia uma pessoa, só com motivo, e a IA dela para na hora; desbloqueada, volta a funcionar.
aqui=$(dirname "$0")
"$aqui/_solta.sh" > /dev/null
diego=$("$aqui/_entrar.sh" diego | grep '^Cookie: ')
manda() { # <caminho> <corpo>
  curl -s -w '\n%{http_code}\n' -X POST "$URL_PAINEL/bloqueios/$1" -H "$diego" -H "Origin: $URL_PAINEL" -H 'Content-Type: application/json' -d "$2"
}
resposta() { "$aqui/_chama.sh" rui consultar_pedido '{"pedido":"120"}' | jq -r '.content[0].text | fromjson | if .resultado == "negado" then .mensagem else .resultado end'; }

[ "$(resposta)" = 'concluído' ]
[ "$(manda bloquear '{"tipo":"pessoa","alvo":"rui","motivo":""}' | tail -n1)" = 400 ]
[ "$(resposta)" = 'concluído' ]

[ "$(manda bloquear '{"tipo":"pessoa","alvo":"rui","motivo":"Suspeita de automação"}' | tail -n1)" = 200 ]
grep -q 'você está bloqueado pela segurança' <<< "$(resposta)"

id=$(curl -s "$URL_CENTRAL/api/bloqueios" -H "Authorization: Bearer $("$aqui/_cracha.sh" diego painel)" | jq -r '.bloqueios[] | select(.alvo == "rui") | .id')
[ "$(manda "$id/desbloquear" '{"motivo":"Era engano"}' | tail -n1)" = 200 ]
[ "$(resposta)" = 'concluído' ]
