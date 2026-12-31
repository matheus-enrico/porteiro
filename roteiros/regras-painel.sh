#!/usr/bin/env bash
# Pelo painel, quem propõe não aprova a própria proposta, outro site não mexe nas regras, e a direção aprova: a página já mostra o limite novo.
source "$(dirname "$0")/_regras.sh"
source "$aqui/_painel.sh"
do_bruno=$(cookie bruno) da_elisa=$(cookie elisa)
pagina() { curl -s "$URL_PAINEL/regras" -H "$1"; }
limpa_proposta
direto='.equipes.gerencia.reembolsar_pedido.valor_direto'

[ "$(propoe "$do_bruno" "$direto = 300" https://outro.example | codigo)" = 403 ]
[ -z "$(aberta)" ]
propoe "$do_bruno" "$direto = 5000" | sed '$d' | jq -e '.campo == "equipes.gerencia.reembolsar_pedido.valor_direto"' > /dev/null

[ "$(propoe "$do_bruno" "$direto = 300" | codigo)" = 200 ]
id=$(aberta)
pagina "$do_bruno" | grep -q 'Espera a aprovação de outra pessoa'
[ "$(manda "/regras/propostas/$id/aprovar" "$do_bruno" '{}' | codigo)" = 403 ]
[ "$(manda "/regras/propostas/$id/aprovar" "$da_elisa" '{}' https://outro.example | codigo)" = 403 ]
[ "$(manda "/regras/propostas/$id/retirar" "$do_bruno" '{}' | codigo)" = 200 ]
[ -z "$(aberta)" ]

propoe "$do_bruno" "$direto = 300" > /dev/null
[ "$(manda "/regras/propostas/$(aberta)/negar" "$da_elisa" '{"motivo":"Agora não"}' | codigo)" = 200 ]
[ "$(regras | jq -c .regras)" = "$antes" ]

propoe "$do_bruno" "$direto = 300" > /dev/null
id=$(aberta)
[ "$(manda "/regras/propostas/$id/aprovar" "$da_elisa" '{}' | codigo)" = 200 ]
pagina "$do_bruno" | grep -q 'Reembolsa até 300,00'
# A mesma aprovação, noutra aba: já foi resolvida.
[ "$(manda "/regras/propostas/$id/aprovar" "$da_elisa" '{}' | codigo)" = 409 ]
