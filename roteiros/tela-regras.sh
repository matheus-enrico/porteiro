#!/usr/bin/env bash
# No painel, a gerência propõe subir o limite direto e não consegue aprovar; a direção aprova pelo celular, e a auditoria acha a mudança no histórico.
source "$(dirname "$0")/_regras.sh"
source "$aqui/_navega.sh" regras
trap 'n close > /dev/null 2>&1 || true; volta' EXIT
sai() { n click 'button.sair' > /dev/null; vejo 'Entre para continuar'; }
tem() { n eval "() => [...document.querySelectorAll('button')].some((b) => b.textContent === '$1')" | grep -qx "$2"; }
direto='[aria-label="Equipe gerência"] .valores input >> nth=0'

entra bruno
vejo 'O que você precisa?'
n click '.telas a:has-text("Regras")' > /dev/null
vejo 'Reembolsa até 200,00 € direto e até 1.000,00 € com aprovação da direção'
n click 'button:has-text("Propor mudança")' > /dev/null
vejo 'Nenhuma mudança ainda'

# O erro mais comum: um valor que não vale. A tela diz o campo, e o que foi escrito continua lá.
n fill "$direto" 5000 > /dev/null
n click 'button:has-text("Ver e enviar")' > /dev/null
n fill '#motivo' 'Muitos reembolsos no Natal' > /dev/null
n click 'button:has-text("Enviar proposta")' > /dev/null
vejo 'É maior que o valor com aprovação'
n eval '() => document.activeElement.value' | grep -qx '"5000"'

n fill "$direto" 300 > /dev/null
n fill '.limites input >> nth=1' 20 > /dev/null
vejo '2 mudanças'
n click 'button:has-text("Ver e enviar")' > /dev/null
vejo 'O que vai mudar'
vejo '300,00 €'
n click 'button:has-text("Enviar proposta")' > /dev/null
vejo 'Proposta feita.'
vejo 'Espera a aprovação de outra pessoa.'
tem Aprovar false
tem Retirar true
sai

n resize 390 844 > /dev/null
entra elisa
vejo 'Elisa Duarte, direção'
n click '.telas a:has-text("Regras")' > /dev/null
vejo 'Proposta de Bruno Sá'
vejo 'libera mais'
vejo 'restringe'
n click 'button:has-text("Aprovar")' > /dev/null
vejo 'As regras novas estão valendo.'
vejo 'Reembolsa até 300,00 € direto'
sai

n resize 1280 800 > /dev/null
entra bruno
vejo 'O que você precisa?'
n goto "$URL_PAINEL/regras" > /dev/null
vejo 'Propostas por Bruno Sá e aprovadas por Elisa Duarte.'
vejo 'Uma solicitação espera aprovação por 20 minutos.'
sai

entra carla
vejo 'Mais antigas'
n select 'label:has-text("Decisão") select' regras_mudadas > /dev/null
vejo 'Regras mudadas'
vejo 'Escrito por quem propôs'
vejo 'Por Bruno Sá (gerência), no painel.'
vejo 'Por Elisa Duarte (direção), no painel.'
vejo '300,00 €'

# As regras tiram dela o histórico, com a tela aberta: o próximo clique já diz.
"$aqui/_muda.sh" '.telas.historico = ["seguranca"]' > /dev/null
n click 'td.q a' > /dev/null
vejo 'Sem permissão'
