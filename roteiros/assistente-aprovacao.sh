#!/usr/bin/env bash
# A gerência pede ao assistente um reembolso que precisa de aprovação, a direção aprova, e o assistente sabe dizer que foi pago.
aqui=$(dirname "$0")
for _ in {1..15}; do # um pedido já muito reembolsado por outro roteiro recusa: tenta outro
  feito=$("$aqui/_conversa.sh" bruno "reembolse 300 € do pedido $("$aqui/_pedido.sh" 101 199), motivo: veio partido" | jq -c '.feito[0]')
  solicitacao=$(jq -r '.solicitacao // empty' <<< "$feito")
  [ -z "$solicitacao" ] || break
done
jq -e '.resultado == "aguardando" and .valor == "300.00"' <<< "$feito" > /dev/null
"$aqui/_conversa.sh" bruno "e aquele reembolso?" | jq -e '.feito[0].resultado == "aguardando"' > /dev/null

[ "$(curl -s -o /dev/null -w '%{http_code}' -X POST "$URL_CENTRAL/api/solicitacoes/$solicitacao/aprovar" -H "Authorization: Bearer $("$aqui/_cracha.sh" elisa painel)")" = 200 ]
# No histórico, sem filtrar por pessoa: scripts/ataques.py repete a primeira consulta que vê, para achar nela o que a Marta fez.
curl -s "$URL_CENTRAL/api/historico?ferramenta=reembolsar_pedido" -H "Authorization: Bearer $("$aqui/_cracha.sh" carla painel)" |
  jq -e --arg s "$solicitacao" '[.linhas[] | select(.solicitacao == $s) | .ia == "assistente"] | length > 0 and all' > /dev/null
"$aqui/_conversa.sh" bruno "e aquele reembolso?" |
  jq -e --arg s "$solicitacao" '.feito[0].resultado == "concluída" and .feito[0].solicitacao == $s and (.resposta | contains("concluída"))' > /dev/null
