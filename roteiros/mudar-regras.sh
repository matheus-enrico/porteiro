#!/usr/bin/env bash
# A gerência propõe subir o limite direto, a direção aprova, e um reembolso de 250 € passa a ser pago na hora; quem propôs não consegue aprovar.
source "$(dirname "$0")/_regras.sh"
direto='.equipes.gerencia.reembolsar_pedido.valor_direto'
[ "$(jq -r "$direto" <<< "$antes")" = 200.00 ]
[ "$("$aqui/_reembolsa.sh" marta "$("$aqui/_pedido.sh" 101 199)" 250.00)" = aguardando ]

# O erro mais comum: um valor que não vale. A resposta diz o campo.
errada=$("$aqui/_propoe.sh" bruno "$direto = 5000")
[ "$(jq -r '.status, .campo, .problema' <<< "$errada" | paste -sd'|')" = '422|equipes.gerencia.reembolsar_pedido.valor_direto|é maior que valor_com_aprovacao' ]
[ "$("$aqui/_propoe.sh" bruno '.fuso = "Asia/Tokyo"' | jq -r .campo)" = fuso ]

feita=$("$aqui/_propoe.sh" bruno "$direto = 300" 'Muitos reembolsos no Natal')
id=$(jq -r .id <<< "$feita")
[ "$(jq -c '.mudancas' <<< "$feita")" = '[{"campo":"equipes.gerencia.reembolsar_pedido.valor_direto","de":"200.00","para":"300.00","sentido":"libera mais"}]' ]
[ "$(resolve aprovar "$id" "$bruno" | tail -n1)" = 403 ]
[ "$(regras | jq -r ".regras$direto, .proposta.nome, .pode.aprovar" | paste -sd'|')" = '200.00|Bruno Sá|true' ]

[ "$(resolve aprovar "$id" "$elisa" | tail -n1)" = 200 ]
[ "$("$aqui/_reembolsa.sh" marta "$("$aqui/_pedido.sh")" 250.00)" = concluído ]
[ "$(resolve aprovar "$id" "$elisa" | sed '$d' | jq -r '.motivo, .situacao' | paste -sd'|')" = 'ja_resolvida|aprovada' ]

# A auditoria vê quem propôs, quem aprovou e o que mudou.
carla=$(painel carla)
linha=$(curl -s "$URL_CENTRAL/api/historico?evento=regras_mudadas" -H "$carla" | jq -r '.linhas[0].id')
[ "$(curl -s "$URL_CENTRAL/api/historico/$linha" -H "$carla" | jq -c '[.[] | [.evento, .pessoa, .mudancas[0].para]]')" = '[["regras_propostas","bruno","300.00"],["regras_mudadas","elisa","300.00"]]' ]
[ "$(curl -s "$URL_CENTRAL/api/regras/versoes" -H "$bruno" | jq -r '.versoes[0] | .propostaPor, .aprovadaPor, .motivo' | paste -sd'|')" = 'Bruno Sá|Elisa Duarte|Muitos reembolsos no Natal' ]
