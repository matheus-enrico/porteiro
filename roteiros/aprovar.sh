#!/usr/bin/env bash
# No painel, a direção aprova ou nega um reembolso que esperava, e a IA de quem pediu fica sabendo.
aqui=$(dirname "$0")
source "$aqui/_navega.sh" aprovar
situacao() { "$aqui/_chama.sh" "${2:-marta}" ver_solicitacao "{\"solicitacao\":\"$1\"}" | jq -r '.content[0].text | fromjson | if .resultado == "negado" then .mensagem else .resultado end'; }
codigo() { curl -s -o /dev/null -w '%{http_code}' "$@"; }

aprovada=$("$aqui/_solicitacao.sh" 211.00)
negada=$("$aqui/_solicitacao.sh" 212.00)
[ "$(situacao "$aprovada")" = 'aguardando' ]
[ "$(situacao "$aprovada" bruno)" = 'solicitação não encontrada' ]

# Nem a IA da própria Elisa aprova, nem outro site com a sessão dela.
[ "$(codigo -X POST "$URL_CENTRAL/api/solicitacoes/$aprovada/aprovar" -H "Authorization: Bearer $("$aqui/_cracha.sh" elisa claude-code)")" = 403 ]
elisa=$("$aqui/_entrar.sh" elisa | grep '^Cookie: ')
[ "$(codigo -X POST "$URL_PAINEL/aprovacoes/$aprovada/aprovar" -H "$elisa" -H 'Origin: https://outro.example')" = 403 ]
[ "$(situacao "$aprovada")" = 'aguardando' ]

entra elisa
vejo 'Elisa Duarte, direção'
vejo 'Texto enviado pela IA, não conferido'
sleep 1
n click "#s-$aprovada .bt-sim" > /dev/null
vejo 'Reembolso de 211,00 € do pedido'
[ "$(situacao "$aprovada")" = 'concluída' ]

sleep 1
n click "#s-$negada button:has-text(\"Negar\")" > /dev/null
n fill "#s-$negada input" 'O pedido já foi trocado' > /dev/null
n click "#s-$negada button[type=submit]" > /dev/null
vejo 'Solicitação de 212,00 € negada'
[ "$(situacao "$negada")" = 'negada' ]
vejo 'Você aprovou.'

# A auditoria vê quem aprovou, e um pagamento só.
carla="Authorization: Bearer $("$aqui/_cracha.sh" carla painel)"
linha=$(curl -s "$URL_CENTRAL/api/historico?pessoa=marta&ferramenta=reembolsar_pedido" -H "$carla" | jq -r --arg s "$aprovada" '[.linhas[] | select(.solicitacao == $s)][0].id')
[ "$(curl -s "$URL_CENTRAL/api/historico/$linha" -H "$carla" | jq -c '[.[].evento]')" = '["aguardando","aprovado","concluido"]' ]
