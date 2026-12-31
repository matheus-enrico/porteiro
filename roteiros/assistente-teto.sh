#!/usr/bin/env bash
# O limite de tokens do dia acaba no meio de uma mensagem: o reembolso já pago aparece como feito, o assistente diz quando volta, e o Claude Code continua.
aqui=$(dirname "$0")
# Vera, porque ninguém mais a usa: gastar o dia dela não faz falta a outro roteiro.
painel="Authorization: Bearer $("$aqui/_cracha.sh" vera painel)"
vera="Authorization: Bearer $("$aqui/_cracha.sh" vera assistente)"
sobra() { curl -sf "$URL_CENTRAL/api/gastos/hoje" -H "$painel" | jq '.teto - .tokens'; }
manda() {
  jq -nc --arg id "$(cat /proc/sys/kernel/random/uuid)" --arg texto "$1" '$ARGS.named' |
    curl -sf -m 65 "$URL_ASSISTENTE/conversa/mensagens" -H "$vera" -H 'Content-Type: application/json' -d @- | jq -c .mensagem
}
limpa() { curl -sf -X POST "$URL_ASSISTENTE/conversa/limpar" -H "$vera"; }

pedido=$("$aqui/_pedido.sh")
limpa
antes=$(sobra); manda olá > /dev/null; ola=$((antes - $(sobra)))
# O que uma pergunta curta reserva. A mensagem do reembolso faz duas: a primeira tem de caber, e a segunda, não.
reserva=$((4 * ola + 3048))
grande=$(printf '€%.0s' {1..990})
# Três passos, do maior para o menor, para não esbarrar nas 60 perguntas por minuto: conversa cheia, uma mensagem grande, uma curta.
while [ "$(sobra)" -gt 19600 ]; do manda "$grande" > /dev/null; done
while [ "$(sobra)" -gt $((reserva + 2500)) ]; do limpa; manda "$grande" > /dev/null; done
while [ "$(sobra)" -gt $((reserva + 1000)) ]; do limpa; manda olá > /dev/null; done
limpa
[ "$(sobra)" -gt $((reserva + 100)) ]

manda "reembolse 10 € do pedido $pedido, veio com defeito" |
  jq -e '.feito[0].resultado == "concluído" and .aviso.tipo == "teto_do_dia" and (.aviso.texto | test("limite do dia acabou.*Volta em")) and .aviso.volta_em != null' > /dev/null
manda olá | jq -e '.aviso.tipo == "teto_do_dia" and .resposta == null' > /dev/null
[ "$(sobra)" -ge 0 ]

"$aqui/_reembolsa.sh" vera "$pedido" 1.00 | grep -qx 'concluído'
carla="Authorization: Bearer $("$aqui/_cracha.sh" carla painel)"
for _ in {1..25}; do
  achadas=$(curl -s "$URL_CENTRAL/api/historico?pessoa=vera&evento=negado" -H "$carla" | jq '[.linhas[] | select(.motivo | startswith("Limite de tokens do dia atingido"))] | length')
  [ "$achadas" = 0 ] || exit 0
  sleep 0.2
done
echo 'a recusa não apareceu no histórico em 5 segundos'; exit 1
