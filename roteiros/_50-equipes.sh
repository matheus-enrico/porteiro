#!/usr/bin/env bash
# Deixa as regras com 50 equipes, o máximo, cada uma com as três ações, uma proposta aberta, e entra como Elisa. Uso: só para medir o tempo.
set -euo pipefail
aqui=$(dirname "$0")
"$aqui/_muda.sh" '.equipes as $e | .equipes += ([range(1; 51 - ($e | keys | map(select(startswith("equipe-") | not)) | length)) | {key: "equipe-\(.)", value: $e.gerencia}] | from_entries)
  | .chamadas_por_minuto |= if . == 60 then 61 else 60 end' > /dev/null
exec "$aqui/_ve-regras.sh"
