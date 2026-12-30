#!/usr/bin/env bash
# Pela IA, a gerência reembolsa até o limite; acima dele, espera uma pessoa ou é negado.
aqui=$(dirname "$0")
pedido=$("$aqui/_pedido.sh")

[ "$("$aqui/_reembolsa.sh" ana "$pedido" 10.00)" = 'a equipe suporte não pode reembolsar' ]
[ "$("$aqui/_reembolsa.sh" bruno "$pedido" 10.00)" = 'concluído' ]
[ "$("$aqui/_reembolsa.sh" bruno "$pedido" 300.00)" = 'aguardando' ]
"$aqui/_reembolsa.sh" bruno 150 1500.00 | grep -q 'passa de 1.000,00 € no pedido'
"$aqui/_reembolsa.sh" bruno "$pedido" 0 | grep -q 'valor'
"$aqui/_reembolsa.sh" bruno "$pedido" 10.001 | grep -q 'valor'
