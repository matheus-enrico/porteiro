#!/usr/bin/env bash
# Deixa uma proposta do Bruno aberta, com o texto de $MARCA no motivo, e escreve o id dela. Aprovada, só muda o prazo em um minuto.
set -euo pipefail
"$(dirname "$0")/_propoe.sh" bruno '.prazo_da_solicitacao_minutos |= if . == 30 then 31 else 30 end' | jq -er .id
