#!/usr/bin/env bash
# Quem tenta usar uma sala sem passar pela central recebe 401, mesmo com o crachá de quem aprova, e nada é consultado nem pago.
aqui=$(dirname "$0")
elisa=$("$aqui/_cracha.sh" elisa painel)
pagamento=$(cat /proc/sys/kernel/random/uuid)

tenta() { curl -s -o /dev/null -w '%{http_code}' "$@"; }
recusa() {
  [ "$(tenta "$@")" = 401 ]
  [ "$(tenta "$@" -H "Authorization: Bearer $elisa")" = 401 ]
  [ "$(tenta "$@" -H "X-Prova: $elisa")" = 401 ]
}

recusa "$URL_SALA_PEDIDOS/pedidos/120"
recusa "$URL_SALA_REEMBOLSOS/pagamentos" -H 'Content-Type: application/json' \
  -d "{\"id\":\"$pagamento\",\"pedido\":120,\"valor\":\"10.00\",\"valor_do_pedido\":\"480.00\"}"
recusa -X POST "$URL_SALA_REEMBOLSOS/pagamentos/$pagamento/encerrar"

[ "$(tenta "$URL_SALA_PEDIDOS/saude")" = 200 ]
[ "$(tenta "$URL_SALA_REEMBOLSOS/saude")" = 200 ]
curl -s "$URL_CENTRAL/interno/chaves" | jq -e '.keys | length == 1 and all(has("d") | not)' > /dev/null
