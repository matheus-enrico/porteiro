#!/usr/bin/env bash
# A mesma pessoa conversa com o assistente em duas abas: a conversa é uma só, e as mensagens nunca se misturam.
aqui=$(dirname "$0")
marta="Authorization: Bearer $("$aqui/_cracha.sh" marta assistente)"
pasta=$(mktemp -d); trap 'rm -rf "$pasta"' EXIT
curl -sf -X POST "$URL_ASSISTENTE/conversa/limpar" -H "$marta"
manda() { # <arquivo> <id> <pedido>
  curl -s -m 65 -o "$pasta/$1" -w '%{http_code}\n' "$URL_ASSISTENTE/conversa/mensagens" -H "$marta" -H 'Content-Type: application/json' \
    -d "{\"id\":\"$2\",\"texto\":\"consulte o pedido $3\"}"
}
uma=$(cat /proc/sys/kernel/random/uuid) outra=$(cat /proc/sys/kernel/random/uuid)
manda 1 "$uma" 120 > "$pasta/c1" & manda 2 "$uma" 120 > "$pasta/c2" & manda 3 "$outra" 150 > "$pasta/c3" &
wait
# Uma por vez: a que chegou com a outra em andamento é recusada com um aviso, e pode ser mandada de novo.
for n in 1 2 3; do grep -qx 200 "$pasta/c$n" || jq -e '.status == 409 and .motivo == "ocupada"' "$pasta/$n" > /dev/null; done
[ "$(manda 1 "$uma" 120)$(manda 2 "$uma" 120)$(manda 3 "$outra" 150)" = $'200200200' ]
cmp "$pasta/1" "$pasta/2"
curl -sf "$URL_ASSISTENTE/conversa" -H "$marta" |
  jq -e '.mensagens | length == 2 and all(.feito | length == 1) and all(.texto == "consulte o pedido " + .feito[0].pedido)' > /dev/null
