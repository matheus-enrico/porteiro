#!/usr/bin/env bash
# Sobe o projeto inteiro da branch atual, para alguém usá-lo de fora (CLIENTE ou o dono).
# Uso: scripts/aplicacao.sh subir | reiniciar | parar     DESLOCA=10000 soma 10000 às portas de partes.json
# Cada parte recebe o endereço das outras (URL_API, URL_WEB...) e, se usar banco, um vazio. O reiniciar
# guarda os dados: serve para ver se eles continuam lá depois de a aplicação cair e voltar.
set -euo pipefail
source "$(dirname "${BASH_SOURCE[0]}")/partes.sh"
cd "$(git rev-parse --show-toplevel)"
DESLOCA=${DESLOCA:-$PORTAS_DA_COPIA}
estado="${XDG_CACHE_HOME:-$HOME/.cache}/esteira/aplicacao-$DESLOCA"
# GRAVA=<pasta>: na porta de sempre fica o gravador (scripts/gravador.py), e a aplicação, numa escondida atrás dele. Só o produto.sh usa.

# O motivo de não subir vai para a saída de erro: quem chama joga a outra fora.
etapa() { passo "$@" >&2; }
monta_parte() { passo "$1: baixar dependências" na_parte "$1" "$2" preparar && passo "$1: montar" na_parte "$1" "$2" construir; }

parar() {
  local arquivo pid
  for arquivo in "$estado"/*.pid; do
    [ -f "$arquivo" ] || continue
    pid=$(<"$arquivo")
    # O pid é também o do grupo, por causa do setsid: cai a parte inteira, e só ela.
    if [[ "$(ps -o args= -p "$pid" 2>/dev/null)" == *esteira-parte* ]]; then
      kill -- "-$pid" 2>/dev/null || true
      for _ in {1..20}; do pgrep -g "$pid" >/dev/null || break; sleep 0.5; done
    fi
    rm -f "$arquivo"
  done
}

subir() {
  mkdir -p "$estado"
  parar
  local pasta linguagem porta pid escuta n=0 grava=()
  while IFS=$'\t' read -r pasta _ porta; do
    porta=$((porta + DESLOCA)) escuta=$(escondida ${#grava[@]})
    export "$(variavel "$pasta")=http://localhost:$porta"
    [ -n "${GRAVA:-}" ] || escuta=$porta
    for pid in $porta $escuta; do
      ! curl -s --noproxy '*' -o /dev/null -m 2 "http://localhost:$pid/" || { echo "A porta $pid já está em uso." >&2; return 1; }
    done
    grava+=("$pasta:$porta:$escuta")
  done < <(partes)
  if [ -n "${GRAVA:-}" ]; then
    # shellcheck disable=SC2016 # expande no bash de dentro
    setsid bash -c 'python3 -I "$@"; exit' esteira-parte "$ESTEIRA_SCRIPTS/gravador.py" "$GRAVA" "${grava[@]}" > "$estado/gravador.log" 2>&1 < /dev/null &
    echo $! > "$estado/gravador.pid"
  fi
  cada_parte monta_parte >&2 || { parar; return 1; }
  while IFS=$'\t' read -r pasta linguagem porta; do
    porta=$((porta + DESLOCA)) escuta=${grava[n]##*:} n=$((n + 1))
    [ -n "${MANTEM:-}" ] || etapa "$pasta: banco de dados" bancos_vazios "app$DESLOCA" "$pasta" < /dev/null || { parar; return 1; }
    [ -z "${GRAVA:-}" ] || etapa "$pasta: anotar as consultas" anota_consultas liga "app$DESLOCA" "$pasta" < /dev/null || { parar; return 1; }
    etapa "$pasta: migrações" com_bancos "app$DESLOCA" "$pasta" na_parte "$pasta" "$linguagem" migrar < /dev/null || { parar; return 1; }
    # shellcheck disable=SC2016 # expande no bash de dentro
    { enderecos "app$DESLOCA" "$pasta"; exec setsid bash -c 'source "$1/partes.sh"; na_parte "$2" "$3" subir "$4"; exit' esteira-parte \
      "$ESTEIRA_SCRIPTS" "$pasta" "$linguagem" "$escuta"; } > "$estado/$pasta.log" 2>&1 < /dev/null &
    pid=$!
    echo "$pid" > "$estado/$pasta.pid"
    for _ in {1..60}; do
      # Qualquer resposta HTTP serve, até 404: quer dizer que está no ar.
      if curl -s --noproxy '*' -o /dev/null -m 2 "http://localhost:$escuta/"; then
        echo "$pasta no ar em http://localhost:$porta (log em $estado/$pasta.log)"
        # shellcheck disable=SC2016
        [[ " $(usa "$pasta" | tr '\n' ' ')" != *" arquivos "* ]] || echo "  ela lê os arquivos de $(com_bancos "app$DESLOCA" "$pasta" bash -c 'echo "$PASTA_ENTRADA"')"
        continue 2
      fi
      kill -0 "$pid" 2>/dev/null || break
      sleep 1
    done
    echo "$pasta não subiu:" >&2
    tail -20 "$estado/$pasta.log" >&2
    parar
    return 1
  done < <(partes)
}

case ${1:-} in
  subir | parar) "$1" ;;
  reiniciar) MANTEM=1 subir ;;
  *) echo "Uso: scripts/aplicacao.sh subir | reiniciar | parar"; exit 1 ;;
esac
