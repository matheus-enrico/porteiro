#!/usr/bin/env bash
# Deixa alguém bloqueado e entra como Diego.
set -euo pipefail
aqui=$(dirname "$0")
"$aqui/_bloqueio.sh" > /dev/null
"$aqui/_entrar.sh" diego
