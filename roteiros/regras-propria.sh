#!/usr/bin/env bash
# A direção propõe uma mudança das regras: ela mesma não consegue aprovar, nem pela tela nem direto na rota, e a segurança aprova.
source "$(dirname "$0")/_regras.sh"
source "$aqui/_painel.sh"
da_elisa=$(cookie elisa) do_diego=$(cookie diego)
limpa_proposta
[ "$(propoe "$da_elisa" '.chamadas_por_minuto = 90' | codigo)" = 200 ]
id=$(aberta)
pagina=$(curl -s "$URL_PAINEL/regras" -H "$da_elisa")
grep -q '>Retirar<' <<< "$pagina"
[ "$(grep -c '>Aprovar<' <<< "$pagina")" = 0 ]
[ "$(manda "/regras/propostas/$id/aprovar" "$da_elisa" '{}' | codigo)" = 403 ]
[ "$(resolve aprovar "$id" "$elisa" | tail -n1)" = 403 ]
[ "$(regras | jq -c .regras)" = "$antes" ]
grep -q '>Aprovar<' <<< "$(curl -s "$URL_PAINEL/regras" -H "$do_diego")"
[ "$(manda "/regras/propostas/$id/aprovar" "$do_diego" '{}' | codigo)" = 200 ]
[ "$(regras | jq .regras.chamadas_por_minuto)" = 90 ]
