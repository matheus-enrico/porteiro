#!/usr/bin/env bash
# Entra como Elisa, que vê e aprova as regras, com uma proposta aberta.
set -euo pipefail
aqui=$(dirname "$0")
"$aqui/_proposta.sh" > /dev/null
exec "$aqui/_entrar.sh" elisa
