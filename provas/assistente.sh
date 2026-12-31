#!/usr/bin/env bash
# Duas metas do assistente (docs/SPEC.md, 4.13 e 8), com os programas de verdade e o modelo de demonstração: 20 pessoas conversando ao
# mesmo tempo, 95% das respostas em até 1 s, e 20 perguntas juntas da mesma pessoa que nunca passam do teto, aqui de 30.000 tokens.
# Uso: provas/assistente.sh     Sobe a aplicação em outras portas, mede e desliga. Leva cerca de 1 minuto.
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
export DESLOCA=10000 NO_PROXY=localhost no_proxy=localhost
pasta=$(mktemp -d)
trap 'scripts/aplicacao.sh parar; rm -rf "$pasta"' EXIT
sed -E 's/^( +tokens_por_pessoa_por_dia:) [0-9]+$/\1 30000/' central/politicas.yaml > "$pasta/politicas.yaml"
grep -q 'dia: 30000$' "$pasta/politicas.yaml"
POLITICAS="$pasta/politicas.yaml" scripts/aplicacao.sh subir > /dev/null
export URL_ENTRADA=http://localhost:18089 URL_CENTRAL=http://localhost:18080 URL_ASSISTENTE=http://localhost:18083 URL_PAINEL=http://localhost:13000

emissor=$(curl -sf "$URL_ENTRADA/.well-known/oauth-protected-resource" | jq -r '.authorization_servers[0]')
keycloak=${emissor%/realms/*}
# O Keycloak daqui é o de teste da esteira, e esta senha também (scripts/servicos.sh).
chave=$(curl -sf "$keycloak/realms/master/protocol/openid-connect/token" -d grant_type=password -d client_id=admin-cli -d username=esteira -d password=esteira | jq -r .access_token)
jq -nc '{ifResourceExists:"FAIL", users:[range(1;21) | {username:"carga\(.)", enabled:true, email:"carga\(.)@exemplo.test", emailVerified:true,
    firstName:"Carga", lastName:"\(.)", groups:["/gerencia"], credentials:[{type:"password", value:"carga\(.)", temporary:false}]}]}' |
  curl -sf -o /dev/null "$keycloak/admin/realms/${emissor##*/}/partialImport" -H "Authorization: Bearer $chave" -H 'Content-Type: application/json' -d @-

python() { PYTHONPATH="$PWD/assistente" uv run --frozen --project assistente python provas/assistente.py "$@"; }
# shellcheck disable=SC2016 # expande no bash de dentro
seq 1 20 | xargs -P 8 -I{} bash -c 'echo "$(roteiros/_cracha.sh carga{} assistente)"' | python conversas

# A prova só vale com a chave do assistente que está no ar, e ela não sai dele. Por isso ele sai, e a prova mostra a sua no lugar.
kill -- "-$(< "${XDG_CACHE_HOME:-$HOME/.cache}/esteira/aplicacao-$DESLOCA/assistente.pid")"
printf '%s\n' "$(roteiros/_cracha.sh bruno assistente)" "$(roteiros/_cracha.sh bruno painel)" | python teto
