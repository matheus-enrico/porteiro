#!/usr/bin/env bash
# No painel, a auditoria passa do histórico para os gastos e vê quanto cada pessoa usou do modelo; a direção não abre essa tela.
aqui=$(dirname "$0")
source "$aqui/_navega.sh" gastos
"$aqui/_conversa.sh" bruno olá > /dev/null

entra carla
vejo 'Mais antigas'
n click '.telas a:has-text("Gastos")' > /dev/null
vejo 'é o teto de cada pessoa por dia'
vejo 'Bruno Sá'
n select 'label:has-text("Período") select' 1 > /dev/null
n fill 'input[role=combobox]' bruno > /dev/null
vejo 'gerência'
n press Enter > /dev/null
for _ in {1..40}; do [ "$(n eval '() => document.querySelectorAll(".gastos tbody tr").length' | sed -n 2p)" != 1 ] || break; sleep 0.25; done
[ "$(n eval '() => document.querySelectorAll(".gastos tbody tr").length' | sed -n 2p)" = 1 ]

elisa=$("$aqui/_entrar.sh" elisa | grep '^Cookie: ')
[ "$(curl -s -o /dev/null -w '%{http_code}' "$URL_PAINEL/gastos" -H "$elisa")" = 403 ]
[ "$(curl -s -o /dev/null -w '%{http_code}' "$URL_PAINEL/assistente" -H "$elisa")" = 403 ]
