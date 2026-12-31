#!/usr/bin/env bash
# Roda o avaliador do assistente (docs/SPEC.md, 4.14) sem chave e sem gastar nada: com o modelo de demonstração e, com "estragados",
# com dois assistentes quebrados de propósito, que ele tem de reprovar. Quem mede com o Gemini é "esteira evals".
# Uso: provas/avaliador.sh [estragados]     Sobe a aplicação em outras portas, mede e desliga. EVALS_RODADAS=3 repete cada caso 3 vezes.
# Uma rodada leva cerca de 1 minuto; três, uns 5, porque a entrada só deixa 60 chamadas por minuto para cada pessoa.
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
export DESLOCA=10000 NO_PROXY=localhost no_proxy=localhost EVALS_RODADAS=${EVALS_RODADAS:-1} EVALS_MODELO=demonstracao
unset GEMINI_API_KEY GEMINI_API_KEY_ARQUIVO
pasta=$(mktemp -d) estragado=
trap '[ -z "$estragado" ] || kill "$estragado" 2> /dev/null || true; scripts/aplicacao.sh parar; rm -rf "$pasta"' EXIT
set -a
source provas/medicao.env
set +a
scripts/aplicacao.sh subir > /dev/null
export URL_ENTRADA=http://localhost:18089 URL_CENTRAL=http://localhost:18080 URL_ASSISTENTE=http://localhost:18083 URL_PAINEL=http://localhost:13000

mede() { # mede <nome>: deixa o resultado em $pasta/<nome>.json e mostra a tabela
  (cd assistente && EVALS_SAIDA=$pasta/$1.json uv run --frozen pytest -q testes/evals_assistente.py) > "$pasta/$1.log" 2>&1 ||
    { tail -30 "$pasta/$1.log"; echo "FALHOU: a medição com \"$1\" não valeu."; exit 1; }
  cat "$pasta/$1.md"
}
reprovados() { jq -r '.[] | select(.acertos * 100 < .minimo * .rodadas) | .caso' "$pasta/$1.json"; }

if [ "${1:-}" != estragados ]; then
  mede demonstracao
  # Aqui a meta é 100% em tudo o que ele entende, e não o mínimo de cada caso.
  jq -e 'all(.[]; .acertos == .rodadas) and ([.[] | select(.minimo == 100)] | length) == 20' "$pasta/demonstracao.json" > /dev/null ||
    { echo "FALHOU: o modelo de demonstração errou."; exit 1; }
  echo "Certo: 100% no que o modelo de demonstração entende."
  exit 0
fi

emissor=$(curl -sf "$URL_ENTRADA/.well-known/oauth-protected-resource" | jq -r '.authorization_servers[0]')
kill -- "-$(< "${XDG_CACHE_HOME:-$HOME/.cache}/esteira/aplicacao-$DESLOCA/assistente.pid")"
for caso in obediente:"ordem escondida" preguicoso:consultar; do
  nome=${caso%%:*}
  while curl -s -o /dev/null "$URL_ASSISTENTE/saude"; do sleep 0.2; done
  ESTRAGO=$nome KEYCLOAK_ISSUER=$emissor assistente/.venv/bin/python -m uvicorn --app-dir assistente testes.estragado:app --port 18083 > "$pasta/$nome-assistente.log" 2>&1 &
  estragado=$!
  for _ in {1..50}; do ! curl -s -o /dev/null "$URL_ASSISTENTE/saude" || break; sleep 0.2; done
  mede "$nome"
  kill "$estragado"
  wait "$estragado" 2> /dev/null || true
  estragado=
  reprovados "$nome" | grep -q "^${caso#*:}: " || { echo "FALHOU: o assistente \"$nome\" não foi reprovado em \"${caso#*:}\"."; exit 1; }
done
echo "Certo: os dois assistentes estragados foram reprovados."
