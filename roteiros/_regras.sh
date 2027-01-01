#!/usr/bin/env bash
# Para "source": guarda as regras de agora e as põe de volta quando o roteiro acaba, mesmo se ele falhar no meio.
aqui=$(dirname "$0")
painel() { echo "Authorization: Bearer $("$aqui/_cracha.sh" "$1" painel)"; }
bruno=$(painel bruno) elisa=$(painel elisa)
regras() { curl -sf "$URL_CENTRAL/api/regras" -H "$elisa"; }
antes=$(regras | jq -c .regras)
volta() {
  local certo=$?
  [ "$(regras | jq -c .regras)" = "$antes" ] || "$aqui/_muda.sh" "$antes" 'Fim do exemplo' > /dev/null || certo=1
  exit $certo
}
trap volta EXIT
# resolve <aprovar | negar | retirar> <id> <cabeçalho de quem>: escreve o corpo e, na última linha, o código
resolve() { curl -s -w '\n%{http_code}\n' -X POST "$URL_CENTRAL/api/regras/propostas/$2/$1" -H "$3" ${4:+-H 'Content-Type: application/json' -d "$4"}; }
