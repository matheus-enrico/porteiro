#!/usr/bin/env bash
# A segurança bloqueia quem propôs, com a tela da direção aberta desde antes: ela clica em aprovar no painel e lê que foi cancelada.
source "$(dirname "$0")/_regras.sh"
source "$aqui/_painel.sh"
"$aqui/_solta.sh" > /dev/null
limpa_proposta
do_rui=$(cookie rui) da_elisa=$(cookie elisa)
[ "$(propoe "$do_rui" '.chamadas_por_minuto = 10000' | codigo)" = 200 ]
id=$(aberta)
grep -q "$id" <<< "$(curl -s "$URL_PAINEL/regras" -H "$da_elisa")"
"$aqui/_bloqueio.sh" > /dev/null
clicou=$(manda "/regras/propostas/$id/aprovar" "$da_elisa" '{}')
[ "$(codigo <<< "$clicou")" = 409 ]
frase <<< "$clicou" | grep -q cancelada
[ "$(regras | jq -c .regras)" = "$antes" ]
"$aqui/_solta.sh" > /dev/null
