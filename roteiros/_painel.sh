# Para "source", depois de _regras.sh: as ações das regras feitas pelo painel, como o navegador faria, com o cookie da sessão.
cookie() { "$aqui/_entrar.sh" "$1" | grep '^Cookie: '; }
# manda <rota> <cookie> <corpo> [de que site]: escreve o corpo da resposta e, na última linha, o código
manda() { curl -s -m 70 -w '\n%{http_code}\n' "$URL_PAINEL$1" -H "$2" -H "Origin: ${4:-$URL_PAINEL}" -H 'Content-Type: application/json' -d "$3"; }
codigo() { tail -n1; }
frase() { sed '$d' | jq -r .mensagem; }
# propoe <cookie> <filtro do jq sobre as regras> [de que site]
propoe() {
  local corpo
  corpo=$(curl -sf "$URL_CENTRAL/api/regras" -H "$elisa" | jq -c "{partida: (.versao.numero | tostring), regras: (.regras | $2 | tojson), motivo: \"Mudança pelo painel\"}")
  manda /regras/propostas "$1" "$corpo" "${3:-}"
}
aberta() { regras | jq -r '.proposta.id // empty'; }
# Só cabe uma proposta aberta: a que outro roteiro deixou é negada antes, por quem não a fez.
limpa_proposta() {
  local id quem=$elisa
  id=$(aberta)
  [ -n "$id" ] || return 0
  [ "$(regras | jq -r .proposta.pessoa)" != elisa ] || quem=$(painel diego)
  resolve negar "$id" "$quem" > /dev/null
}
