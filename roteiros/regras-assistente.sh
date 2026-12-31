#!/usr/bin/env bash
# As regras tiram o assistente de quem está conversando, ou baixam o teto: no painel a pessoa lê por quê e vê o gasto e o teto novos, sem gastar mais.
source "$(dirname "$0")/_regras.sh"
source "$aqui/_painel.sh"
da_ana=$(cookie ana)
fala() { manda /assistente/mensagens "$da_ana" "$(jq -nc --arg id "$(cat /proc/sys/kernel/random/uuid)" '{id: $id, texto: "consulte o pedido 120"}')"; }
gasto() { curl -sf "$URL_CENTRAL/api/gastos/hoje" -H "$(painel ana)" | jq .tokens; }
fala | sed '$d' | jq -e '.respondida.feito[0].resultado == "concluído"' > /dev/null
usado=$(gasto)

# Sem consultar pedidos pelo assistente, não sobra nada que o suporte possa fazer por ele.
"$aqui/_muda.sh" '.equipes.suporte.consultar_pedido.ias -= ["assistente"]' > /dev/null
veio=$(fala)
[ "$(codigo <<< "$veio")" = 403 ]
frase <<< "$veio" | grep -qi 'não pode usar o assistente'
# Sem a tela: ela some do cabeçalho na página seguinte, com o mesmo login.
"$aqui/_muda.sh" "$antes | .telas.assistente = [\"gerencia\"] | .telas.gastos += [\"suporte\"]" > /dev/null
[ "$(fala | codigo)" = 403 ]
[ "$(curl -s "$URL_PAINEL/gastos" -H "$da_ana" | grep -c 'href="/assistente"')" = 0 ]

"$aqui/_muda.sh" "$antes | .gastos.tokens_por_pessoa_por_dia = 1 | .telas.gastos += [\"suporte\"]" > /dev/null
grep -q 'href="/assistente"' <<< "$(curl -s "$URL_PAINEL/gastos" -H "$da_ana")"
fala | sed '$d' | jq -e --argjson g "$usado" '.respondida.aviso.tipo == "teto_do_dia" and .hoje.tokens == $g and .hoje.teto == 1' > /dev/null
[ "$(gasto)" = "$usado" ]
