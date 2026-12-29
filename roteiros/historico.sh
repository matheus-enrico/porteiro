#!/usr/bin/env bash
# No painel, a auditoria vê o que cada IA pediu e o que foi decidido, e filtra; as outras equipes não abrem a tela.
aqui=$(dirname "$0")
source "$aqui/_navega.sh" historico

pedido=$("$aqui/_pedido.sh")
"$aqui/_chama.sh" ana consultar_pedido "{\"pedido\":\"$pedido\"}" > /dev/null
"$aqui/_reembolsa.sh" ana "$pedido" 10.00 > /dev/null
for valor in 10.00 300.00 1500.00; do "$aqui/_reembolsa.sh" bruno "$pedido" $valor > /dev/null; done

entra carla
vejo 'Carla Pinto, auditoria'
vejo 'A equipe suporte não pode reembolsar'
n click 'tbody tr:has-text("300,00 €") >> nth=0' > /dev/null
vejo 'Texto enviado pela IA, não conferido'

n fill 'input[role=combobox]' bru > /dev/null
vejo 'gerência'
n press Enter > /dev/null
vejo 'Bruno Sá'
n select 'label:has-text("Decisão") select' aguardando > /dev/null
vejo '300,00 €'
[ "$(n eval '() => new Set([...document.querySelectorAll("tbody td.d")].map(d => d.textContent)).size' | sed -n 2p)" = 1 ]

n click 'button.sair' > /dev/null
vejo 'Entre para continuar'
entra diego
vejo 'A sua tela ainda não está pronta'
n goto "$URL_PAINEL/historico" > /dev/null
vejo 'Sem permissão'
