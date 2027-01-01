#!/usr/bin/env bash
# A segurança bloqueia quem propôs uma mudança das regras: a direção, que ia aprovar, lê que ela foi cancelada, e nada muda.
source "$(dirname "$0")/_regras.sh"
"$aqui/_solta.sh" > /dev/null
id=$("$aqui/_propoe.sh" rui '.chamadas_por_minuto = 10000' | jq -er .id)
"$aqui/_bloqueio.sh" > /dev/null
[ "$(resolve aprovar "$id" "$elisa" | sed '$d' | jq -r '.motivo, .situacao' | paste -sd'|')" = 'ja_resolvida|cancelada' ]
[ "$(regras | jq -c .regras)" = "$antes" ]
"$aqui/_solta.sh" > /dev/null
[ "$(regras | jq -c .proposta)" = null ]
