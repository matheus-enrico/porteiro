#!/usr/bin/env bash
# Pelo painel, a gerência pede ao assistente um reembolso de 300 €, a direção aprova na tela dela, e o assistente conta que foi concluído.
aqui=$(dirname "$0")
marta=$("$aqui/_entrar.sh" marta | grep '^Cookie: ')
manda() {
  jq -nc --arg id "$(cat /proc/sys/kernel/random/uuid)" --arg texto "$1" '$ARGS.named' |
    curl -s -m 70 "$URL_PAINEL/assistente/mensagens" -H "$marta" -H "Origin: $URL_PAINEL" -H 'Content-Type: application/json' -d @-
}
for _ in {1..15}; do # um pedido já muito reembolsado por outro roteiro recusa: tenta outro
  pedido=$("$aqui/_pedido.sh" 101 199)
  solicitacao=$(manda "reembolse 300 € do pedido $pedido, motivo: veio partido" | jq -r '.respondida.feito[0] | select(.resultado == "aguardando") | .solicitacao')
  [ -z "$solicitacao" ] || break
done
[ -n "$solicitacao" ]
grep -q 'Aguardando aprovação' <<< "$(curl -s "$URL_PAINEL/assistente" -H "$marta")"
elisa=$("$aqui/_entrar.sh" elisa | grep '^Cookie: ')
[ "$(curl -s -o /dev/null -w '%{http_code}' -X POST "$URL_PAINEL/aprovacoes/$solicitacao/aprovar" -H "$elisa" -H "Origin: $URL_PAINEL")" = 200 ]
manda "e aquele reembolso?" | jq -e --arg s "$solicitacao" '.respondida.feito[0] | .resultado == "concluída" and .solicitacao == $s' > /dev/null
# De outro site, com a mesma sessão, nada é mandado.
[ "$(curl -s -o /dev/null -w '%{http_code}' -X POST "$URL_PAINEL/assistente/mensagens" -H "$marta" -H 'Origin: https://outro.example' -d '{}')" = 403 ]
limpa() { curl -s -o /dev/null -w '%{http_code}' -X POST "$URL_PAINEL/assistente/limpar" -H "$marta" -H "Origin: $1" -H 'Content-Type: application/json' -d '{}'; }
conversa() { curl -s "$URL_PAINEL/assistente/conversa" -H "$marta" | jq '.mensagens | length'; }
# "Começar de novo" apaga a conversa, e só pelo próprio painel.
[ "$(limpa https://outro.example)" = 403 ]
[ "$(conversa)" -gt 0 ]
[ "$(limpa "$URL_PAINEL")" = 200 ]
[ "$(conversa)" = 0 ]
