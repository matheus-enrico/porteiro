#!/usr/bin/env bash
# A meta da seção 8 do SPEC, com o caminho completo: Keycloak, entrada, central e salas de verdade. 100 pessoas ao mesmo tempo, 95% das
# respostas em até 0,3 s, sem erro. desempenho.json não serve: ele repete um crachá só, e a 61ª chamada do minuto seria recusada.
# Uso: provas/carga.sh     Sobe a aplicação em outras portas, cria 200 pessoas só nela, mede e desliga. Leva cerca de 1 minuto.
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
export DESLOCA=10000 NO_PROXY=localhost no_proxy=localhost
scripts/aplicacao.sh subir > /dev/null
trap 'scripts/aplicacao.sh parar' EXIT
export URL_ENTRADA=http://localhost:18089 URL_PAINEL=http://localhost:13000

emissor=$(curl -sf "$URL_ENTRADA/.well-known/oauth-protected-resource" | jq -r '.authorization_servers[0]')
keycloak=${emissor%/realms/*}
# O Keycloak daqui é o de teste da esteira, e esta senha também (scripts/servicos.sh).
chave=$(curl -sf "$keycloak/realms/master/protocol/openid-connect/token" -d grant_type=password -d client_id=admin-cli -d username=esteira -d password=esteira | jq -r .access_token)
jq -nc '{ifResourceExists:"FAIL", users:[range(1;201) | {username:"carga\(.)", enabled:true, email:"carga\(.)@exemplo.test", emailVerified:true,
    firstName:"Carga", lastName:"\(.)", groups:["/gerencia"], credentials:[{type:"password", value:"carga\(.)", temporary:false}]}]}' |
  curl -sf -o /dev/null "$keycloak/admin/realms/${emissor##*/}/partialImport" -H "Authorization: Bearer $chave" -H 'Content-Type: application/json' -d @-

# Um pedido para cada pessoa: assim ninguém gasta o limite por pedido de outra.
# shellcheck disable=SC2016 # expande no bash de dentro
seq 1 200 | xargs -P 8 -I{} bash -c 'echo "$(roteiros/_cracha.sh carga{} claude-code) $((200 + {}))"' | go run provas/carga.go
