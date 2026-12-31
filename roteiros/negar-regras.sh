#!/usr/bin/env bash
# Uma proposta de regras é negada, com motivo, ou retirada por quem a fez: nada muda, e só cabe uma aberta por vez.
source "$(dirname "$0")/_regras.sh"
id=$("$aqui/_proposta.sh")

# Outra pessoa não consegue propor enquanto esta espera, e lê de quem ela é.
corpo=$(regras | jq -c '{partida: .versao.numero, regras: (.regras | .chamadas_por_minuto = 70), motivo: "x"}')
[ "$(curl -s "$URL_CENTRAL/api/regras/propostas" -H "$elisa" -H 'Content-Type: application/json' -d "$corpo" | jq -r '.status, .motivo, .autor' | paste -sd'|')" = '409|ja_ha_proposta|Bruno Sá' ]

[ "$(resolve negar "$id" "$bruno" | tail -n1)" = 403 ]
[ "$(resolve retirar "$id" "$elisa" | tail -n1)" = 403 ]
[ "$(resolve negar "$id" "$elisa" '{"motivo":"Fica como está"}' | tail -n1)" = 200 ]
[ "$(resolve aprovar "$id" "$elisa" | sed '$d' | jq -r '.situacao')" = negada ]

id=$("$aqui/_proposta.sh")
[ "$(resolve retirar "$id" "$bruno" | tail -n1)" = 200 ]
[ "$(regras | jq -c '.regras')" = "$antes" ]
[ "$(regras | jq -c '.proposta')" = null ]
[ "$(curl -s "$URL_CENTRAL/api/historico?evento=regras_canceladas" -H "$(painel carla)" | jq -r '.linhas[0].motivo')" = 'Retirada por quem propôs' ]
