#!/usr/bin/env bash
# Usa o produto inteiro de fora, como quem o recebe: sobe tudo, repete os roteiros e mede o desempenho.
# Uso: scripts/produto.sh [nome do roteiro | telas | ataques]
#   roteiros/<funcao>.sh   um por função, com a resposta esperada. Recebe URL_<PASTA> de cada parte (e ENTRADA_<PASTA>, a pasta de arquivos que ela lê) e falha se algo
#                          sair diferente. A primeira linha diz o que a função faz para a pessoa: juntos, são o mapa do produto.
#   roteiros/_<nome>.sh    peça usada pelos outros, como pegar um token. Não roda sozinho.
#   desempenho.json        os limites da seção 8 do SPEC: [{"nome": "listar recados", "parte": "api", "caminho": "/recados",
#                          "antes": "roteiros/_dados.sh", "contem": "\"texto\"", "simultaneos": 10, "pedidos": 300, "p95_ms": 200}]
#                          Também aceita "metodo" e "corpo". O "antes" prepara os dados, e cada linha que ele escreve
#                          vira um cabeçalho dos pedidos. O "contem" é um texto que toda resposta tem de trazer: uma lista
#                          vazia é rápida, e não prova nada.
#   telas.json             as telas a fotografar: [{"nome": "inicio", "parte": "web", "caminho": "/", "antes": "roteiros/_dados.sh"}]
#                          O "antes" é opcional e enche a tela com exemplos: tela vazia não mostra nada. As fotos ficam em
#                          ~/telas/<projeto>. Reprova só o que se mede: contraste, texto cortado, página que rola para o lado, erro no console.
#   permissoes.json        em projeto com login, quem pode usar cada rota. O formato está no começo de scripts/ataques.py
# No fim, scripts/ataques.py repete os pedidos dos roteiros com entrada estranha, sem login e como outra pessoa.
set -uo pipefail
source "$(dirname "${BASH_SOURCE[0]}")/partes.sh"
cd "$(git rev-parse --show-toplevel)" || exit 1
FOLGA=${DESEMPENHO_FOLGA:-1} # o porteiro usa 2: a máquina do GitHub é mais lenta e varia

shopt -s nullglob
roteiros=(roteiros/[!_]*.sh)
case ${1:-} in '' | ataques) ;; telas) roteiros=() ;; *) roteiros=("roteiros/$1.sh") ;; esac
if [ "$(partes | wc -l)" -eq 0 ]; then echo "O projeto ainda não tem código."; exit 0; fi
com_visual() { grep -q '^Visual: escolhido' docs/DESIGN.md 2> /dev/null; }
if [ ${#roteiros[@]} -eq 0 ] && [ ! -s desempenho.json ] && [ ! -s telas.json ] && ! com_visual; then echo "Ainda não há roteiros nem limites de desempenho."; exit 0; fi

export DESLOCA=$((20000 + PORTAS_DA_COPIA))
GRAVACAO=
case ${1:-} in '' | ataques) [ ${#roteiros[@]} -eq 0 ] || GRAVACAO=$(mktemp -d) ;; esac
anota() { local pasta; [ -z "$GRAVACAO" ] || for pasta in $(partes | cut -f1); do anota_consultas "$1" "app$DESLOCA" "$pasta" > /dev/null 2>&1; done; }
trap '"$ESTEIRA_SCRIPTS/aplicacao.sh" parar; anota apaga; rm -rf "$GRAVACAO"' EXIT
GRAVA=$GRAVACAO "$ESTEIRA_SCRIPTS/aplicacao.sh" subir > /dev/null || exit 1
registra produto "${1:-tudo}"
# A pasta de arquivos de cada parte chega aos roteiros em ENTRADA_<PASTA>.
entradas() {
  local pasta
  for pasta in $(jq -r '.[] | select(.usa // [] | index("arquivos")) | .pasta' partes.json); do
    export "$(variavel "$pasta" | sed 's/^URL_/ENTRADA_/')=$DISCO/$(nome_do_banco "app$DESLOCA" "$pasta")"
  done
}
# Vale também quando quem chama o navegador é uma peça (_<nome>.sh) que o roteiro usa. Comentário não conta.
usa_navegador() { # <roteiro>
  local arquivo
  for arquivo in "$1" roteiros/_*.sh; do
    [ "$arquivo" = "$1" ] || grep -vE '^ *#' "$1" | grep -F "${arquivo##*/}" > /dev/null || continue
    if grep -vE '^ *#' "$arquivo" | grep '\bnavegador\b' > /dev/null; then return 0; fi
  done
  return 1
}
erros=0 fotografar=()
# O navegador só existe na microVM: no GitHub, as telas não são conferidas.
# Vêm antes dos roteiros, que deixam sobras na tela.
if [ -z "${1:-}" ] || [ "$1" = telas ]; then
  if [ ! -s telas.json ]; then
    # Quem escolheu um visual tem telas, e elas têm de ser olhadas.
    ! com_visual || { echo "FALHOU: falta telas.json, com as telas do produto. O formato está no começo de scripts/produto.sh."; erros=1; }
  elif command -v telas > /dev/null; then
    while IFS=$'\t' read -r nome parte caminho antes <&6; do
      endereco=http://localhost:$(($(jq -r --arg p "$parte" '.[] | select(.pasta == $p) | .porta' partes.json) + DESLOCA))
      if [ "$antes" != - ] && ! saida=$(
        while IFS=$'\t' read -r pasta _ porta; do export "$(variavel "$pasta")=http://localhost:$((porta + DESLOCA))"; done < <(partes)
        entradas; NO_PROXY=localhost timeout -k 5 120 bash -euo pipefail "$antes" 2>&1 < /dev/null); then
        printf 'FALHOU: tela %s: %s\n%s\n' "$nome" "$antes" "$(tail -15 <<< "$saida")"; erros=1; continue
      fi
      fotografar+=("$nome=$endereco$caminho")
    done 6< <(jq -r '.[] | [.nome, .parte, .caminho, .antes // "-"] | @tsv' telas.json)
    [ ${#fotografar[@]} -eq 0 ] || telas "$HOME/telas/$(basename "$PWD")" "${fotografar[@]}" || erros=1
  fi
fi
for roteiro in ${roteiros[@]+"${roteiros[@]}"}; do
  [ -f "$roteiro" ] || { echo "Não existe $roteiro."; exit 1; }
  oque=$(sed -nE '2s/^# *//p' "$roteiro")
  [ -n "$oque" ] || { echo "FALHOU: $roteiro: a segunda linha tem de dizer, num comentário, o que a função faz."; erros=1; continue; }
  if usa_navegador "$roteiro" && ! command -v navegador > /dev/null; then echo "pulado  $oque (precisa do navegador, que só existe na microVM)"; continue; fi
  saida=$(
    while IFS=$'\t' read -r pasta _ porta; do export "$(variavel "$pasta")=http://localhost:$((porta + DESLOCA))"; done < <(partes)
    entradas
    NO_PROXY=localhost timeout -k 5 120 bash -euo pipefail "$roteiro" 2>&1 < /dev/null
  ) && certo=sim || certo=
  # Roteiro que passa com tudo fora do ar não confere nada.
  if [ -n "$certo" ] && (
    while IFS=$'\t' read -r pasta _ _; do export "$(variavel "$pasta")=http://localhost:9"; done < <(partes)
    timeout -k 5 60 bash -euo pipefail "$roteiro" > /dev/null 2>&1 < /dev/null
  ); then echo "FALHOU: $oque ($roteiro): passa até com a aplicação fora do ar, então não confere nada."; erros=1; continue; fi
  if [ -n "$certo" ]; then echo "ok      $oque"; else printf 'FALHOU: %s (%s)\n%s\n' "$oque" "$roteiro" "$(tail -15 <<< "$saida")"; erros=1; fi
done

while IFS=$'\t' read -r parte porta; do export "$(variavel "$parte")=http://localhost:$((porta + DESLOCA))"; done < <(partes | cut -f1,3)
entradas
if [ -s desempenho.json ] && [ -z "${1:-}" ]; then
  # Mede direto na aplicação, sem o gravador no meio e sem o banco anotando.
  anota desliga
  n=0; [ -z "$GRAVACAO" ] || for parte in $(partes | cut -f1); do export "$(variavel "$parte" | sed 's/^URL_/DIRETO_/')=$(escondida $n)"; n=$((n + 1)); done
  python3 -I - "$FOLGA" <<'PY' || erros=1
import concurrent.futures as cf, http.client, json, os, statistics, subprocess, sys, time, urllib.parse
folga, ruim = float(sys.argv[1]), False
for m in json.load(open("desempenho.json")):
    nome = m["parte"].upper().replace("-", "_")
    url = urllib.parse.urlsplit(os.environ["URL_" + nome])
    porta = int(os.environ.get("DIRETO_" + nome, url.port))
    cabecalhos = {"Host": url.netloc} | ({"Content-Type": "application/json"} if m.get("corpo") is not None else {})
    if m.get("antes"):
        r = subprocess.run(["bash", "-euo", "pipefail", m["antes"]], capture_output=True, text=True, timeout=180)
        if r.returncode: print(f"FALHOU: desempenho: {m['antes']}: {r.stderr[-300:]}"); ruim = True; continue
        cabecalhos.update(l.split(": ", 1) for l in r.stdout.splitlines() if ": " in l)
    contem = m.get("contem")
    if not contem: print(f'FALHOU: {m["nome"]}: falta "contem" em desempenho.json, um texto que toda resposta certa traz'); ruim = True; continue
    corpo = m.get("corpo")
    corpo = json.dumps(corpo).encode() if corpo is not None and not isinstance(corpo, str) else corpo
    quem, total = int(m.get("simultaneos", 1)), int(m.get("pedidos", 200))
    def pessoa(quantos):
        tempos, falhas, c = [], 0, http.client.HTTPConnection(url.hostname, porta, timeout=30)
        for _ in range(quantos):
            t = time.perf_counter()
            try:
                c.request(m.get("metodo", "GET"), m["caminho"], corpo, cabecalhos); r = c.getresponse(); veio = r.read()
                falhas += r.status >= 400 or contem.encode() not in veio
            except OSError: falhas += 1; c.close()
            tempos.append((time.perf_counter() - t) * 1000)
        return tempos, falhas
    medidas, falhas = [], 0
    for rodada in range(4):  # a primeira só aquece
        with cf.ThreadPoolExecutor(quem) as grupo: partes = list(grupo.map(pessoa, [max(1, total // quem)] * quem))
        tempos = sorted(t for p, _ in partes for t in p)
        if rodada: medidas.append(tempos[min(len(tempos) - 1, int(len(tempos) * .95))]); falhas += sum(f for _, f in partes)
    # Mais um, agora pela porta de sempre: com todos estes dados, scripts/ataques.py conta as consultas que ele faz.
    pessoa_final = http.client.HTTPConnection(url.hostname, url.port, timeout=30)
    try: pessoa_final.request(m.get("metodo", "GET"), m["caminho"], corpo, cabecalhos); pessoa_final.getresponse().read()
    except OSError: pass
    pessoa_final.close()
    p95, limite = statistics.median(medidas), m["p95_ms"] * folga
    certo = p95 <= limite and not falhas
    ruim |= not certo
    print(f"{'ok     ' if certo else 'FALHOU:'} {m['nome']}: 95% das respostas em até {p95:.0f} ms, com {quem} ao mesmo tempo (limite {limite:.0f} ms)" + (f", {falhas} respostas com erro ou sem {contem}" if falhas else ""))
sys.exit(ruim)
PY
fi

if [ -n "$GRAVACAO" ]; then
  anota liga
  descricao=$(n=0
    while IFS=$'\t' read -r pasta linguagem porta <&4; do
      rotas=$(com_bancos "app$DESLOCA" "$pasta" na_parte "$pasta" "$linguagem" rotas 2>&1 < /dev/null) || { echo "$rotas" >&2; exit 1; }
      jq -n --arg pasta "$pasta" --argjson oficial $((porta + DESLOCA)) --argjson direto "$(escondida $n)" --arg banco "$(nome_do_banco "app$DESLOCA" "$pasta")" \
        --arg usa "$(usa "$pasta")" --arg rotas "$rotas" '{$pasta, $oficial, $direto, $banco, usa: ($usa | split("\n")), rotas: [$rotas | split("\n")[] | select(test("^[A-Z]+ /"))] | unique}'
      n=$((n + 1))
    done 4< <(partes) | jq -cs .) && NO_PROXY=localhost python3 -I "$ESTEIRA_SCRIPTS/ataques.py" "$GRAVACAO" "$descricao" || erros=1
fi
[ $erros -ne 0 ] || echo "Produto ok."
exit $erros
