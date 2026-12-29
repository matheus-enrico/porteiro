# Peça dos roteiros de tela: entra no painel como uma pessoa e espera pelo que ela veria. Uso: source _navega.sh <nome da aba>
aba="$1-$$"
n() { local comando=$1; shift; navegador "$comando" -s="$aba" "$@" < /dev/null; }
trap 'n close > /dev/null 2>&1 || true' EXIT
vejo() { # espera até 10 s pelo texto na tela
  local texto; texto=$(jq -n --arg t "$1" '$t')
  for _ in {1..40}; do ! n eval "() => document.body.innerText.includes($texto)" | grep -qx true || return 0; sleep 0.25; done
  echo "não apareceu: $1"; n eval '() => document.body.innerText' | head -40; return 1
}
entra() {
  n open "$URL_PAINEL/" > /dev/null
  n click 'a[href="/entrar"]' > /dev/null
  n fill '#username' "$1" > /dev/null; n fill '#password' "$1" > /dev/null; n click '#kc-login' > /dev/null
}
