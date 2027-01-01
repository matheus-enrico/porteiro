#!/usr/bin/env bash
# Confere, de fora, o projeto que "docker compose up" deixou no ar (docs/SPEC.md, 4.11): portas, senhas, isolamento, bancos separados,
# dados guardados, e o caminho do Bruno e da Elisa. Diz o que falhou. Leva pouco mais de 1 minuto.
# Uso: provas/compose.sh     na pasta do projeto, já no ar. Precisa também de jq, curl e python3.
# No meio, derruba e sobe de novo o projeto, sem apagar nada. O "down -v" é provado num projeto à parte, só com o banco.
set -uo pipefail
cd "$(dirname "$0")/.." || exit 1
unset KEYCLOAK_ISSUER # quem diz onde entrar é a entrada, como para uma IA
export NO_PROXY=localhost,127.0.0.1 no_proxy=localhost,127.0.0.1
PROGRAMAS="assistente central entrada painel sala-pedidos sala-reembolsos"
SERVICOS="$PROGRAMAS postgres keycloak"
OUTRO="porteiro-prova-$$"
pasta=$(mktemp -d)
trap 'docker rm -f "$OUTRO-entrada" > /dev/null 2>&1; docker compose -p "$OUTRO" down -v > /dev/null 2>&1; rm -rf "$pasta"' EXIT

# As conferências não dependem umas das outras: correm juntas, e "espera" mostra os resultados em ordem.
erros=0 quantas=0
confere() { # confere <o que se espera> <comando...>: o comando falha, ou escreve o que está errado
  quantas=$((quantas + 1))
  {
    if dito=$("${@:2}" 2>&1) && [ -z "$dito" ]; then echo "ok      $1"; else
      echo "FALHOU  $1"; sed 's/^/          /' <<< "${dito:-(sem detalhe)}" | head -8
    fi
  } > "$pasta/dito-$quantas" &
}
espera() {
  local n
  wait
  for ((n = 1; n <= quantas; n++)); do
    cat "$pasta/dito-$n"
    ! grep -q '^FALHOU' "$pasta/dito-$n" || erros=$((erros + 1))
  done
  quantas=0
}
c() { docker compose "$@"; }
id_de() { c ps -aq "$1"; }

no_ar() {
  local servico
  for servico in $SERVICOS; do
    [ -n "$(c ps -q --status running "$servico")" ] || { echo "$servico não está no ar"; return 1; }
  done
}
if ! no_ar; then echo "Suba antes: docker compose up -d --wait"; exit 1; fi

# As portas de fora podem ter sido trocadas ao subir.
export PORTA_ENTRADA PORTA_PAINEL PORTA_KEYCLOAK URL_ENTRADA URL_PAINEL
PORTA_ENTRADA=$(c port entrada 8089 | cut -d: -f2) PORTA_PAINEL=$(c port painel 3000 | cut -d: -f2) PORTA_KEYCLOAK=$(c port keycloak 8080 | cut -d: -f2)
URL_ENTRADA=http://localhost:$PORTA_ENTRADA URL_PAINEL=http://localhost:$PORTA_PAINEL
# shellcheck disable=SC2046 # um id por palavra
definicoes() { docker inspect $(for servico in segredos $SERVICOS; do id_de "$servico"; done); }
definicoes > "$pasta/definicoes.json"

portas() {
  jq -r '.[] | .Config.Labels["com.docker.compose.service"] as $s | .HostConfig.PortBindings // {} | to_entries[] | .value[] | "\($s) \(.HostIp)"' "$pasta/definicoes.json" |
    sort | diff - <(printf '%s 127.0.0.1\n' entrada keycloak painel)
}
portas_de_sempre() {
  env -u PORTA_ENTRADA -u PORTA_PAINEL -u PORTA_KEYCLOAK docker compose --env-file /dev/null config --format json |
    jq -r '.services | to_entries[] | .key as $s | .value.ports[]? | "\($s) \(.published)"' | sort | diff - <(printf 'entrada 8090\nkeycloak 8180\npainel 3000\n')
}
sem_poder() { # os contêineres do projeto e o que cada um tem a mais do que devia
  jq -r '.[] | .HostConfig as $h | .Config as $c | $c.Labels["com.docker.compose.service"] as $s
    | (if $s != "segredos" and ($c.User | test("^(|0|root)(:|$)")) then "\($s) roda como root" else empty end),
      (if $h.ReadonlyRootfs then empty else "\($s) escreve nos próprios arquivos" end),
      (if $h.CapDrop == ["ALL"] and $h.Privileged == false and ($s == "segredos" or ($h.CapAdd // []) == []) then empty else "\($s) tem privilégios" end),
      (if any($h.SecurityOpt[]?; startswith("no-new-privileges")) then empty else "\($s) pode ganhar privilégios" end),
      (if $h.Memory > 0 and $h.NanoCpus > 0 then empty else "\($s) não tem limite de memória ou CPU" end)' "$pasta/definicoes.json"
}
de_dentro() { # o mesmo, visto por quem está lá dentro
  local servico
  for servico in assistente central painel sala-reembolsos; do
    [ "$(c exec -T "$servico" id -u)" != 0 ] || echo "$servico roda como root"
    ! c exec -T "$servico" sh -c 'echo x > /app/x' 2> /dev/null || echo "$servico escreveu em /app"
  done
}
sem_docker() {
  jq -r '.[] | .Config.Labels["com.docker.compose.service"] as $s
    | (.Mounts[] | select(.Source + .Destination | test("docker\\.sock|/run/docker|containerd")) | "\($s) alcança \(.Source)"),
      (.Config.Env[] | select(startswith("DOCKER_HOST")) | "\($s) conhece o Docker")' "$pasta/definicoes.json"
}

# As senhas ficam só num arquivo que some no fim. Nunca aparecem na tela nem na linha de um comando.
c exec -T postgres sh -c 'for f in /segredos/*; do cat "$f"; echo; done' > "$pasta/senhas"
c exec -T keycloak cat /segredos/administrador >> "$pasta/senhas"; echo >> "$pasta/senhas"
# A chave do Gemini, se a pessoa pôs uma, é procurada nos mesmos lugares.
cp "$pasta/senhas" "$pasta/segredos"
[ ! -s chave/gemini ] || tr -d '[:space:]' < chave/gemini >> "$pasta/segredos"
senhas_boas() {
  [ "$(grep -cE '^[A-Za-z0-9]{30,}$' "$pasta/senhas")" = 5 ] && [ "$(sort -u "$pasta/senhas" | wc -l)" -eq 5 ] || echo "esperava 5 senhas longas e diferentes"
}
senhas_escondidas() {
  local imagem
  ! grep -qFf "$pasta/segredos" "$pasta/definicoes.json" || echo "há senha em docker inspect"
  for imagem in $(jq -r '.[].Image' "$pasta/definicoes.json" | sort -u); do
    ! { docker image inspect "$imagem"; docker history --no-trunc "$imagem"; } | grep -qFf "$pasta/segredos" || echo "há senha na imagem $imagem"
  done
  ! c logs --no-color 2> /dev/null | grep -qFf "$pasta/segredos" || echo "há senha nos logs"
  ! git grep -qFf "$pasta/segredos" 2> /dev/null || echo "há senha no Git"
}
chave_escondida() { # com uma chave inventada, numa entrada à parte. Ela só fala com o Google quando alguém pergunta algo.
  local inventada=AIzaInventadaPelaProva$RANDOM$RANDOM id
  jq -r '.[] | .Config.Labels["com.docker.compose.service"] as $s | .Mounts[] | select(.Source | endswith("/chave")) | "\($s) \(.RW)"' "$pasta/definicoes.json" | diff - <(echo "entrada false")
  mkdir "$pasta/chave" && echo "$inventada" > "$pasta/chave/gemini" && chmod 755 "$pasta/chave" && chmod 644 "$pasta/chave/gemini"
  id=$(docker run -d --name "$OUTRO-entrada" --network none -v "$pasta/chave:/chave:ro" -e GEMINI_API_KEY_ARQUIVO=/chave/gemini -e KEYCLOAK_ISSUER=http://x -e URL_ENTRADA=http://x \
    -e URL_CENTRAL=http://x -e URL_ASSISTENTE=http://x "$(docker inspect -f '{{.Image}}' "$(id_de entrada)")")
  sleep 2
  [ "$(docker inspect -f '{{.State.Running}}' "$id")" = true ] || { echo "a entrada não subiu com a chave"; docker logs "$id" 2>&1 | grep -vF "$inventada" | tail -3; }
  ! { docker inspect "$id"; docker logs "$id" 2>&1; } | grep -qF "$inventada" || echo "a chave aparece"
  ! git check-ignore -q chave/gemini && echo "o Git não ignora chave/gemini"
  docker rm -f "$id" > /dev/null
}
cada_um_a_sua() {
  jq -r '.[] | .Config.Labels["com.docker.compose.service"] as $s | select($s != "segredos") | .Mounts[] | select(.Name // "" | test("segredos")) | "\($s) \(.Name | sub("^.*_segredos-"; "")) \(.RW)"' "$pasta/definicoes.json" |
    sort | diff - <(printf 'central central false\nkeycloak keycloak false\npostgres banco false\nsala-pedidos sala-pedidos false\nsala-reembolsos sala-reembolsos false\n')
}

# As salas não têm terminal: quem tenta é um Node que entra na rede delas. Ele lê "nome endereço porta" e diz o que alcançou.
SONDA='const net = require("net"), dns = require("dns").promises;
const tenta = (host, port) => new Promise((ok) => { const s = net.connect({ host, port, timeout: 2000 }); s.on("connect", () => { s.destroy(); ok(true); }); s.on("error", () => ok(false)); s.on("timeout", () => { s.destroy(); ok(false); }); });
const alvos = require("fs").readFileSync(0, "utf8").trim().split("\n").map((l) => l.split(" "));
Promise.all(alvos.map(async ([nome, host, porta]) => ((porta === "dns" ? await dns.lookup(host).then(() => true, () => false) : await tenta(host, +porta)) ? nome : null))).then((r) => { console.log([...new Set(r.filter(Boolean))].sort().join(" ")); process.exit(0); });'
node=$(docker inspect -f '{{.Image}}' "$(id_de painel)")
alcanca() { # alcanca <de qual serviço>: escreve quem ele alcança, por nome e por cada endereço
  {
    jq -r --argjson p '{"assistente":8083,"central":8080,"entrada":8089,"painel":3000,"sala-pedidos":8081,"sala-reembolsos":8082,"postgres":5432,"keycloak":8080}' '
      .[] | .Config.Labels["com.docker.compose.service"] as $s | select($p[$s]) | ($s, (.NetworkSettings.Networks[].IPAddress | select(. != ""))) | "\($s) \(.) \($p[$s])"' "$pasta/definicoes.json"
    printf 'internet 1.1.1.1 443\ninternet 8.8.8.8 53\ninternet example.com 443\ninternet example.com dns\n'
    docker network inspect $(docker network ls -q --filter "label=com.docker.compose.project=$projeto") | jq -r '.[].IPAM.Config[]?.Gateway // empty' |
      while read -r porta_de_saida; do printf 'este-computador %s %s\n' "$porta_de_saida" "$PORTA_KEYCLOAK" "$porta_de_saida" 22 "$porta_de_saida" 8180; done
  } | docker run --rm -i --network "container:$(id_de "$1")" --cap-drop ALL --entrypoint node "$node" -e "$SONDA"
}
projeto=$(jq -r '.[0].Config.Labels["com.docker.compose.project"]' "$pasta/definicoes.json")
so_alcanca() { # so_alcanca <serviço> <todos os que ele alcança, em ordem>. A própria sala conta.
  local visto
  visto=$(alcanca "$1")
  [ "$visto" = "$2" ] || echo "alcança: ${visto:-ninguém}. Esperava: $2"
}

entra_no_banco() { # entra_no_banco <usuário> <banco> <comando>. Pela rede, porque por dentro o PostgreSQL não pede senha.
  # shellcheck disable=SC2016 # expande lá dentro
  c exec -T postgres sh -c 'PGPASSWORD=$(cat "/segredos/$1") exec psql -h postgres -U "$1" -d "$2" -Atc "$3"' - "$@"
}
bancos_separados() {
  local de para
  for de in central sala_pedidos sala_reembolsos; do
    [ "$(entra_no_banco $de $de 'select 1')" = 1 ] || echo "$de não entra no próprio banco"
    for para in central sala_pedidos sala_reembolsos postgres template1; do
      [ $de = $para ] || ! entra_no_banco $de $para 'select 1' > /dev/null 2>&1 || echo "$de abriu o banco $para"
      [ $de = $para ] || [ $para = template1 ] || ! entra_no_banco $de $de "set role $para" > /dev/null 2>&1 || echo "$de virou $para"
    done
  done
  ! c exec -T -e PGPASSWORD=errada postgres psql -h postgres -U central -d central -c 'select 1' > /dev/null 2>&1 || echo "entrou com a senha errada"
}

texto() { jq -r '.content[0].text | fromjson | .resultado'; }
novo_id() { python3 -c 'import uuid; print(uuid.uuid4())'; }
caminho() { # Bruno pede, Elisa aprova no painel, e o Bruno fica sabendo. Deixa o id da solicitação em $pasta/solicitacao
  local pedido elisa solicitacao="" direto
  roteiros/_chama.sh bruno consultar_pedido '{"pedido":"120"}' | grep -q '480.00' || { echo "o Bruno não consultou o pedido 120"; return; }
  [ "$(roteiros/_chama.sh ana reembolsar_pedido "{\"pedido\":\"120\",\"valor\":\"1.00\",\"motivo\":\"x\",\"id\":\"$(novo_id)\"}" | texto)" = negado ] || echo "a Ana reembolsou"
  for _ in {1..5}; do # um pedido já muito reembolsado por outra rodada desta prova recusa: tenta outro
    pedido=$(roteiros/_pedido.sh)
    direto=$(roteiros/_chama.sh bruno reembolsar_pedido "{\"pedido\":\"$pedido\",\"valor\":\"50.00\",\"motivo\":\"Produto com defeito\",\"id\":\"$(novo_id)\"}" | texto)
    solicitacao=$(roteiros/_chama.sh bruno reembolsar_pedido "{\"pedido\":\"$pedido\",\"valor\":\"300.00\",\"motivo\":\"Produto com defeito\",\"id\":\"$(novo_id)\"}" | jq -r '.content[0].text | fromjson | .solicitacao // empty')
    [ -z "$solicitacao" ] || break
  done
  [ "$direto" = concluído ] || echo "o reembolso de 50 € deu: $direto"
  [ -n "$solicitacao" ] || { echo "o de 300 € não esperou aprovação"; return; }
  elisa=$(roteiros/_entrar.sh elisa | grep '^Cookie: ')
  curl -s -m 20 -X POST "$URL_PAINEL/aprovacoes/$solicitacao/aprovar" -H "$elisa" -H "Origin: $URL_PAINEL" | grep -q 'Reembolso de 300,00 €' || echo "a Elisa não conseguiu aprovar"
  echo "$solicitacao" > "$pasta/solicitacao"
  situacao_da_solicitacao
}
conversa() { # como o navegador faria: o assistente não atende fora do Docker
  local bruno ana pedido dito
  pedido=$(roteiros/_pedido.sh)
  bruno=$(roteiros/_entrar.sh bruno | grep '^Cookie: ') ana=$(roteiros/_entrar.sh ana | grep '^Cookie: ')
  manda() { # manda <cookie>
    jq -nc --arg id "$(novo_id)" --arg texto "reembolse 5 € do pedido $pedido, veio com defeito" '$ARGS.named' |
      curl -s -m 65 "$URL_PAINEL/assistente/mensagens" -H "$1" -H "Origin: $URL_PAINEL" -H 'Content-Type: application/json' -d @-
  }
  dito=$(manda "$bruno")
  jq -e '[.. | objects | select(.ferramenta? == "reembolsar_pedido") | .resultado] | any(. == "concluído" or . == "aguardando")' <<< "$dito" > /dev/null || echo "o reembolso do Bruno: ${dito:0:300}"
  [ -s chave/gemini ] || jq -e '[.. | objects | .demonstracao?] | any(. == true)' <<< "$dito" > /dev/null || echo "sem chave, não respondeu o modelo de demonstração"
  dito=$(manda "$ana")
  jq -e '[.. | objects | select(.ferramenta? == "reembolsar_pedido") | .resultado] | all(. == "negado")' <<< "$dito" > /dev/null || echo "o reembolso da Ana: ${dito:0:300}"
}
situacao_da_solicitacao() {
  local visto
  visto=$(roteiros/_chama.sh bruno ver_solicitacao "{\"solicitacao\":\"$(cat "$pasta/solicitacao")\"}" | texto)
  [ "$visto" = concluída ] || echo "a solicitação está: ${visto:-sem resposta}"
}
# A central não atende por fora: quem a lê é o Node do painel, por dentro. O crachá vai pela entrada padrão, e não na linha do comando.
regras_de_agora() {
  roteiros/_cracha.sh elisa painel | c exec -T painel node -e 'fetch(process.env.URL_CENTRAL + "/api/regras", { headers: { Authorization: "Bearer " + require("fs").readFileSync(0, "utf8").trim() } })
    .then((r) => r.text()).then((t) => process.stdout.write(t))'
}
prazo() { regras_de_agora | jq -r .regras.prazo_da_solicitacao_minutos; }
muda_pelo_painel() { # muda_pelo_painel <filtro do jq sobre as regras>: o Bruno propõe, e a Elisa aprova
  local bruno elisa corpo id
  bruno=$(roteiros/_entrar.sh bruno | grep '^Cookie: ') elisa=$(roteiros/_entrar.sh elisa | grep '^Cookie: ')
  corpo=$(regras_de_agora | jq -c "{partida: (.versao.numero | tostring), regras: (.regras | $1 | tojson), motivo: \"Prova do Compose\"}")
  curl -sf -m 20 -o /dev/null "$URL_PAINEL/regras/propostas" -H "$bruno" -H "Origin: $URL_PAINEL" -H 'Content-Type: application/json' -d "$corpo" || { echo "o Bruno não conseguiu propor"; return 1; }
  id=$(regras_de_agora | jq -r .proposta.id)
  curl -sf -m 20 -o /dev/null -X POST "$URL_PAINEL/regras/propostas/$id/aprovar" -H "$elisa" -H "Origin: $URL_PAINEL" || { echo "a Elisa não conseguiu aprovar"; return 1; }
}
regra_pela_tela() {
  regras_de_agora > "$pasta/regras"
  [ "$(jq -r '.proposta' "$pasta/regras")" = null ] || { echo "há uma proposta esperando: resolva-a antes, no painel"; return; }
  muda_pelo_painel '.prazo_da_solicitacao_minutos |= if . == 45 then 46 else 45 end' || return
  prazo > "$pasta/prazo"
  [ "$(cat "$pasta/prazo")" != "$(jq -r .regras.prazo_da_solicitacao_minutos "$pasta/regras")" ] || echo "o prazo não mudou"
}
saida_de_emergencia() { # no fim, devolve as regras que a pessoa tinha antes desta prova
  local do_arquivo
  do_arquivo=$(awk '$1 == "prazo_da_solicitacao_minutos:" { print $2 }' central/politicas.yaml)
  REGRAS_DO_ARQUIVO=sim c up -d --no-build --wait central > /dev/null 2>&1 || { echo "a central não subiu com REGRAS_DO_ARQUIVO=sim"; return; }
  [ "$(prazo)" = "$do_arquivo" ] || echo "o prazo é $(prazo), e o do arquivo é $do_arquivo"
  env -u REGRAS_DO_ARQUIVO docker compose up -d --no-build --wait central > /dev/null 2>&1 || { echo "a central não voltou sem ela"; return; }
  [ "$(prazo)" = "$do_arquivo" ] || echo "sem a variável, o prazo virou $(prazo)"
  [ "$(regras_de_agora | jq -cS .regras)" = "$(jq -cS .regras "$pasta/regras")" ] || muda_pelo_painel "$(jq -c .regras "$pasta/regras")"
}
volta_igual() {
  c down > /dev/null 2>&1 && c up -d --no-build --wait > /dev/null 2>&1 || { echo "não voltou"; return; }
  { c exec -T postgres sh -c 'for f in /segredos/*; do cat "$f"; echo; done'; c exec -T keycloak cat /segredos/administrador; echo; } | cmp -s - "$pasta/senhas" || echo "as senhas mudaram"
  situacao_da_solicitacao
  [ "$(prazo)" = "$(cat "$pasta/prazo")" ] || echo "a regra mudada no painel virou $(prazo), e era $(cat "$pasta/prazo")"
}
sobras() { docker volume ls -q --filter "label=com.docker.compose.project=$OUTRO"; }
outro_computador() { # um projeto novo faz outras senhas, e down -v não deixa nada
  c -p "$OUTRO" up -d --no-build --wait postgres > /dev/null 2>&1 || { echo "o segundo projeto não subiu"; return; }
  c -p "$OUTRO" exec -T postgres sh -c 'for f in /segredos/*; do cat "$f"; echo; done' > "$pasta/outras"
  [ "$(wc -l < "$pasta/outras")" -eq 4 ] && ! grep -qFf "$pasta/outras" "$pasta/senhas" || echo "as senhas se repetem"
  [ -n "$(sobras)" ] || echo "ele não criou volume nenhum"
  c -p "$OUTRO" down -v > /dev/null 2>&1
  [ -z "$(sobras)" ] || echo "sobrou: $(sobras)"
}

confere "só entrada, painel e Keycloak atendem fora do Docker, e só em 127.0.0.1" portas
confere "as portas de sempre são 8090, 3000 e 8180" portas_de_sempre
confere "sem root, somente leitura, sem privilégios, com limite de memória e CPU" sem_poder
confere "de dentro, ninguém é root nem escreve no programa" de_dentro
confere "nenhum programa alcança o Docker" sem_docker
confere "as senhas nasceram, longas e diferentes" senhas_boas
confere "nenhuma senha em docker inspect, imagem, log ou Git" senhas_escondidas
confere "cada programa recebe só a própria senha" cada_um_a_sua
confere "a chave do Gemini só chega à entrada, e não aparece em docker inspect nem no log" chave_escondida
confere "a sala-pedidos só alcança a central e o banco" so_alcanca sala-pedidos "central postgres sala-pedidos"
confere "a sala-reembolsos só alcança a central e o banco" so_alcanca sala-reembolsos "central postgres sala-reembolsos"
# Sem isto, uma sonda quebrada diria que está tudo isolado.
confere "a mesma sonda, na central, alcança todos com quem ela fala" so_alcanca central "central entrada keycloak postgres sala-pedidos sala-reembolsos"
confere "o assistente só alcança a entrada e o Keycloak" so_alcanca assistente "assistente entrada keycloak"
confere "no PostgreSQL, ninguém abre o banco de outro" bancos_separados
confere "outro projeto nasce com outras senhas, e down -v apaga tudo" outro_computador
confere "o Bruno consulta e reembolsa, a Elisa aprova, e o Bruno fica sabendo" caminho
confere "o Bruno conversa no painel, o assistente reembolsa, e a Ana é negada" conversa
espera
confere "o Bruno propõe uma regra no painel, a Elisa aprova, e ela vale" regra_pela_tela
espera
confere "parar e subir de novo guarda os dados, as senhas e a regra mudada no painel" volta_igual
espera
confere "REGRAS_DO_ARQUIVO=sim traz de volta as regras do arquivo" saida_de_emergencia
espera

echo
if [ $erros -ne 0 ]; then echo "$erros conferência(s) falharam."; exit 1; fi
echo "Tudo certo."
