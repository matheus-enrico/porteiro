#!/usr/bin/env bash
# A direção nega um reembolso que esperava, com motivo: nada é pago, a IA de quem pediu fica sabendo, e aprovar depois já não vale.
aqui=$(dirname "$0")
id=$("$aqui/_solicitacao.sh" 217.00)
elisa=$("$aqui/_entrar.sh" elisa | grep '^Cookie: ')
resolve() { # <aprovar | negar> <origem>
  curl -s -w '\n%{http_code}\n' -X POST "$URL_PAINEL/aprovacoes/$id/$1" -H "$elisa" -H "Origin: $2" -H 'Content-Type: application/json' -d '{"motivo":"O pedido já foi trocado"}'
}

[ "$(resolve negar https://outro.example | tail -n1)" = 403 ]
feito=$(resolve negar "$URL_PAINEL")
[ "$(tail -n1 <<< "$feito")" = 200 ]
grep -q 'Solicitação de 217,00 € negada' <<< "$feito"
[ "$(resolve aprovar "$URL_PAINEL" | tail -n1)" = 409 ]

[ "$("$aqui/_chama.sh" marta ver_solicitacao "{\"solicitacao\":\"$id\"}" | jq -r '.content[0].text | fromjson | .resultado')" = 'negada' ]
carla="Authorization: Bearer $("$aqui/_cracha.sh" carla painel)"
linha=$(curl -s "$URL_CENTRAL/api/historico?pessoa=marta&ferramenta=reembolsar_pedido" -H "$carla" | jq -r --arg s "$id" '[.linhas[] | select(.solicitacao == $s)][0].id')
[ "$(curl -s "$URL_CENTRAL/api/historico/$linha" -H "$carla" | jq -c '[.[].evento]')" = '["aguardando","negado"]' ]
