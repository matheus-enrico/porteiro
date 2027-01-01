#!/usr/bin/env bash
# Um reembolso espera a direção, e as regras mudam: quem passa a aprovar o vê, quem aprovava lê "sem permissão", e sem a ação ele é negado.
source "$(dirname "$0")/_regras.sh"
diego=$(painel diego)
aprova() { curl -s -X POST "$URL_CENTRAL/api/solicitacoes/$1/aprovar" -H "$2"; }
ve() { for n in 1 2 3 4 5; do curl -s "$URL_CENTRAL/api/solicitacoes?pagina=$n" -H "$2"; done | jq -r --arg i "$1" '.solicitacoes[]? | select(.id == $i) | .situacao'; }

id=$("$aqui/_solicitacao.sh" 218.00)
[ "$(ve "$id" "$elisa")" = aguardando ]
"$aqui/_muda.sh" '.telas.aprovacoes = ["direcao", "seguranca"] | .equipes.gerencia.reembolsar_pedido.aprovadores = "seguranca"' > /dev/null
[ "$(ve "$id" "$elisa")" = '' ]
[ "$(aprova "$id" "$elisa" | jq -r .motivo)" = sem_permissao ]
[ "$(ve "$id" "$diego")" = aguardando ]
[ "$(aprova "$id" "$diego" | jq -r .situacao)" = concluida ]

outra=$("$aqui/_solicitacao.sh" 219.00)
"$aqui/_muda.sh" 'del(.equipes.gerencia.reembolsar_pedido)' > /dev/null
aprova "$outra" "$elisa" | grep -q 'a equipe gerencia não pode reembolsar'
[ "$(ve "$outra" "$elisa")" = negada ]
