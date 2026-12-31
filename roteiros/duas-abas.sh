#!/usr/bin/env bash
# A direção aprova a mesma solicitação em duas abas quase juntas: o cliente recebe uma vez só, e a segunda aba explica.
aqui=$(dirname "$0")
id=$("$aqui/_solicitacao.sh" 213.00)
elisa=$("$aqui/_entrar.sh" elisa | grep '^Cookie: ')
pasta=$(mktemp -d); trap 'rm -rf "$pasta"' EXIT
for aba in 1 2; do
  curl -s -w '\n%{http_code}\n' -X POST "$URL_PAINEL/aprovacoes/$id/aprovar" -H "$elisa" -H "Origin: $URL_PAINEL" > "$pasta/$aba" &
done
wait
[ "$(tail -qn1 "$pasta"/* | sort | paste -sd' ')" = '200 409' ]
grep -Eq 'já foi (concluída|aprovada)' "$pasta"/*
carla="Authorization: Bearer $("$aqui/_cracha.sh" carla painel)"
[ "$(curl -s "$URL_CENTRAL/api/historico?pessoa=marta&evento=concluido&ferramenta=reembolsar_pedido" -H "$carla" | jq --arg s "$id" '[.linhas[] | select(.solicitacao == $s)] | length')" = 1 ]
