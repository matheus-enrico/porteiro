#!/usr/bin/env bash
# A pessoa entra com o próprio login, e cada crachá só serve onde foi feito para servir.
aqui=$(dirname "$0")
codigo() { curl -s -o /dev/null -w '%{http_code}' "$@"; }

# Sem crachá, a IA descobre sozinha onde entrar.
recusa=$(curl -s -D - -o /dev/null -X POST "$URL_ENTRADA/mcp")
grep -q '^HTTP/1.1 401' <<< "$recusa"
aviso=$(grep -i '^WWW-Authenticate:' <<< "$recusa" | grep -oE 'https?://[^",]+')
[ "$aviso" = "$URL_ENTRADA/.well-known/oauth-protected-resource" ]
[ "$(curl -s "$aviso" | jq -r .resource)" = "$URL_ENTRADA/mcp" ]

ia="Authorization: Bearer $("$aqui/_cracha.sh" elisa claude-code)"
painel="Authorization: Bearer $("$aqui/_cracha.sh" elisa painel)"
[ "$(codigo "$URL_CENTRAL/api/eu" -H "$ia")" = 403 ]
[ "$(codigo -X POST "$URL_ENTRADA/mcp" -H "$painel" -H 'Content-Type: application/json' -d '{}')" = 403 ]
[ "$(codigo "$URL_CENTRAL/api/eu" -H "${painel}x")" = 401 ]
[ "$(curl -s "$URL_CENTRAL/api/eu" -H "$painel" | jq -r .nome)" = 'Elisa Duarte' ]

# Pelo painel, só um cookie que o JavaScript não lê.
grep -q 'Entre para continuar' <<< "$(curl -s "$URL_PAINEL/")"
curl -s -D - -o /dev/null "$URL_PAINEL/entrar" | grep -iE '^set-cookie: sessao=[^;]+;.*HttpOnly'
[ "$(curl -s -o /dev/null -w '%{redirect_url}' "$URL_PAINEL/entrar/volta?code=x&state=y")" = "$URL_PAINEL/?login=recusado" ]

ana=$("$aqui/_entrar.sh" ana | grep '^Cookie: ')
[ "$(curl -s -o /dev/null -w '%{redirect_url}' "$URL_PAINEL/" -H "$ana")" = "$URL_PAINEL/assistente" ]
bia=$("$aqui/_entrar.sh" bia | grep '^Cookie: ')
grep -q 'Sem telas nesta versão' <<< "$(curl -s "$URL_PAINEL/" -H "$bia")"
[ "$(codigo "$URL_PAINEL/historico" -H "$ana")" = 403 ]

# Só o próprio painel encerra a sessão.
[ "$(codigo -X POST "$URL_PAINEL/sair" -H "$ana" -H 'Origin: https://outro.example')" = 403 ]
[ "$(codigo -X POST "$URL_PAINEL/sair" -H "$ana" -H "Origin: $URL_PAINEL")" = 303 ]
[ "$(curl -s -o /dev/null -w '%{redirect_url}' "$URL_PAINEL/historico" -H "$ana")" = "$URL_PAINEL/" ]
