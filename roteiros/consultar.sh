#!/usr/bin/env bash
# Pela IA, a pessoa consulta um pedido da loja e vê só as ferramentas que pode usar.
aqui=$(dirname "$0")
consulta() { "$aqui/_chama.sh" "$1" consultar_pedido "{\"pedido\":\"$2\"}" | jq -r '.content[0].text | fromjson'; }

[ "$(consulta ana 120 | jq -c .pedido)" = '{"numero":120,"situacao":"entregue","data":"2026-12-02","valor":"480.00"}' ]
[ "$(consulta ana 99999 | jq -r .mensagem)" = 'pedido não encontrado' ]
consulta ana 12a | jq -r .mensagem | grep -q 'só tem algarismos, como 120'
consulta elisa 120 | jq -r .mensagem | grep -q 'a equipe direcao não pode consultar'

lista() {
  curl -s "$URL_CENTRAL/mcp" -H "Authorization: Bearer $("$aqui/_cracha.sh" "$1" claude-code)" -H 'Content-Type: application/json' \
    -H 'Accept: application/json, text/event-stream' -d '{"jsonrpc":"2.0","id":1,"method":"tools/list"}' | jq -c '[.result.tools[].name] | sort'
}
[ "$(lista ana)" = '["consultar_pedido"]' ]
[ "$(lista elisa)" = '[]' ]
lista bruno | grep -q '"reembolsar_pedido"'
