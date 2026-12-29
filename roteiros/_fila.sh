#!/usr/bin/env bash
# Deixa algumas solicitações aguardando e entra como Elisa.
set -euo pipefail
aqui=$(dirname "$0")
for valor in 201.00 215.50 240.00; do "$aqui/_solicitacao.sh" $valor > /dev/null; done
"$aqui/_entrar.sh" elisa
