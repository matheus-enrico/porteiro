#!/usr/bin/env bash
# Entra no Keycloak como a pessoa faria no navegador (com PKCE) e escreve o crachá. Uso: _cracha.sh <pessoa> <claude-code | codex | assistente | painel>
# Nenhum cliente aceita senha direto: por isso a peça preenche o formulário de login.
set -euo pipefail
exec python3 -I - "$1" "$2" <<'PY'
import base64, hashlib, html, http.cookiejar, json, os, re, secrets, sys, urllib.error, urllib.parse, urllib.request
pessoa, cliente = sys.argv[1:]
abre = urllib.request.build_opener(urllib.request.ProxyHandler({}))
if "KEYCLOAK_ISSUER" in os.environ:
    emissor = os.environ["KEYCLOAK_ISSUER"]
else:  # quem diz onde entrar é a própria entrada, como para uma IA
    emissor = json.load(abre.open(os.environ["URL_ENTRADA"] + "/.well-known/oauth-protected-resource", timeout=10))["authorization_servers"][0]
base = emissor + "/protocol/openid-connect"
volta = os.environ["URL_PAINEL"] + "/entrar/volta" if cliente in ("painel", "assistente") else "http://localhost:33418/callback"
prova = secrets.token_urlsafe(48)
desafio = base64.urlsafe_b64encode(hashlib.sha256(prova.encode()).digest()).rstrip(b"=").decode()


class NaoSegue(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *a): return None


navega = urllib.request.build_opener(urllib.request.ProxyHandler({}), NaoSegue, urllib.request.HTTPCookieProcessor(
    http.cookiejar.CookieJar(http.cookiejar.DefaultCookiePolicy(secure_protocols=("http", "https")))))
pergunta = {"client_id": cliente, "response_type": "code", "scope": "openid", "redirect_uri": volta,
            "code_challenge": desafio, "code_challenge_method": "S256", "state": "x"}
if cliente != "painel" and "URL_ENTRADA" in os.environ: pergunta["resource"] = os.environ["URL_ENTRADA"] + "/mcp"
pagina = navega.open(base + "/auth?" + urllib.parse.urlencode(pergunta), timeout=20).read().decode()
formulario = html.unescape(re.search(r'action="([^"]+)"', pagina)[1])
try: navega.open(formulario, urllib.parse.urlencode({"username": pessoa, "password": pessoa}).encode(), timeout=20); sys.exit("o login não voltou")
except urllib.error.HTTPError as e: destino = e.headers.get("Location", "")
codigo = urllib.parse.parse_qs(urllib.parse.urlsplit(destino).query)["code"][0]
troca = {"grant_type": "authorization_code", "client_id": cliente, "code": codigo, "redirect_uri": volta, "code_verifier": prova}
print(json.load(abre.open(base + "/token", urllib.parse.urlencode(troca).encode(), timeout=20))["access_token"])
PY
