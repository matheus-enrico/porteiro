#!/usr/bin/env bash
# Escreve os cabeçalhos que identificam a pessoa. Uso: _entrar.sh carla (pelo painel: crachá do painel e cookie) | _entrar.sh ana-ia (pelo Claude Code)
# _entrar.sh ana-as (crachá que o painel pede para falar com o assistente)
set -euo pipefail
aqui=$(dirname "$0")
if [[ $1 == *-ia ]]; then
  echo "Authorization: Bearer $("$aqui/_cracha.sh" "${1%-ia}" claude-code)"
  exit
fi
if [[ $1 == *-as ]]; then
  echo "Authorization: Bearer $("$aqui/_cracha.sh" "${1%-as}" assistente)"
  exit
fi
echo "Authorization: Bearer $("$aqui/_cracha.sh" "$1" painel)"
exec python3 -I - "$1" <<'PY'
import html, http.cookiejar, os, re, sys, urllib.error, urllib.parse, urllib.request
painel, pessoa = os.environ["URL_PAINEL"], sys.argv[1]


class SoOPasso(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *a): return None


guarda = http.cookiejar.CookieJar(http.cookiejar.DefaultCookiePolicy(secure_protocols=("http", "https")))
navega = urllib.request.build_opener(urllib.request.ProxyHandler({}), SoOPasso, urllib.request.HTTPCookieProcessor(guarda))


def destino(endereco, corpo=None):
    try: navega.open(endereco, corpo, timeout=20); sys.exit(f"{endereco} não levou a lugar nenhum")
    except urllib.error.HTTPError as e: return urllib.parse.urljoin(endereco, e.headers.get("Location") or sys.exit(f"{endereco} respondeu {e.code}"))


formulario = html.unescape(re.search(r'action="([^"]+)"', navega.open(destino(painel + "/entrar"), timeout=20).read().decode())[1])
fim = destino(destino(formulario, urllib.parse.urlencode({"username": pessoa, "password": pessoa}).encode()))
if fim != painel + "/": sys.exit(f"o login acabou em {fim}")
# Quem conversa com o assistente ainda busca, sem tela, o crachá com que o painel fala com ele.
try: navega.open(painel + "/", timeout=20); inicio = ""  # quem não tem tela fica no início
except urllib.error.HTTPError as e: inicio = e.headers.get("Location")
if inicio == "/assistente":
    fim = destino(destino(destino(destino(painel + "/assistente"))))
    if fim != painel + "/assistente": sys.exit(f"o login do assistente acabou em {fim}")
print("Cookie: sessao=" + next(c.value for c in guarda if c.name == "sessao"))
# Todo navegador diz de que site veio um POST. Sem isto, o painel recusaria pelo site, e não pela pessoa.
print("Origin: " + painel)
PY
