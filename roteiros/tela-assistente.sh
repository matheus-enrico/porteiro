#!/usr/bin/env bash
# No painel, a gerência conversa com o assistente, vê o reembolso como feito e quanto já gastou, e passa para os gastos; o suporte lê que nada foi feito.
aqui=$(dirname "$0")
source "$aqui/_navega.sh" assistente
manda() { n fill '#mensagem' "$1" > /dev/null; n press Enter > /dev/null; }
gasto() { n eval '() => document.querySelector(".abre p").textContent' | grep -o 'Hoje: [0-9.]*'; }
pedido=$("$aqui/_pedido.sh")
curl -sf -X POST "$URL_ASSISTENTE/conversa/limpar" -H "Authorization: Bearer $("$aqui/_cracha.sh" bruno assistente)"

# Um login só: o crachá do assistente vem sem tela.
entra bruno
vejo 'O que você precisa?'
vejo 'Bruno Sá, gerência'
antes=$(gasto)
manda "reembolse 50 € do pedido $pedido, veio com defeito"
vejo "Reembolso do pedido $pedido"
vejo 'Informado pelo Porteiro'
vejo 'Concluído'
vejo 'Escrito pela IA'
vejo 'Modelo de demonstração'
[ "$(gasto)" != "$antes" ]
n reload > /dev/null
vejo "Reembolso do pedido $pedido"
n eval '() => document.cookie' | grep -qx '""'

n click '.telas a:has-text("Gastos")' > /dev/null
vejo 'tokens hoje, de'
n fill 'input[role=combobox]' bru > /dev/null
vejo 'gerência'
n press Enter > /dev/null
vejo 'Bruno Sá'
n click '.telas a:has-text("Assistente")' > /dev/null
vejo "Reembolso do pedido $pedido"
n click 'button:has-text("Começar de novo")' > /dev/null
vejo 'O que você precisa?'

n click 'button.sair' > /dev/null
vejo 'Entre para continuar'
entra ana
vejo 'Ana Prado, suporte'
manda "reembolse 50 € do pedido $pedido, veio com defeito"
vejo 'Nada foi feito no Porteiro com esta mensagem.'
n goto "$URL_PAINEL/gastos" > /dev/null
vejo 'Sem permissão'
