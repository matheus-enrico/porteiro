#!/usr/bin/env bash
# Deixa nas mudanças anteriores uma com o texto de $MARCA no motivo.
set -euo pipefail
"$(dirname "$0")/_muda.sh" '.prazo_da_solicitacao_minutos |= if . == 30 then 31 else 30 end'
