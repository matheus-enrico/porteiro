#!/bin/sh
# Cria as senhas na primeira vez que o projeto sobe neste computador, e nunca as troca. Cada programa recebe só a sua, num volume que
# os outros não montam. Quem precisa conhecer as dos programas é o PostgreSQL, para criar os usuários.
set -eu
umask 077

nova() { head -c 32 /dev/urandom | base64 | tr -d '/+=\n'; }

# guarda <arquivo> <dono>: grava o que chega pela entrada. O nome certo só aparece com o arquivo inteiro.
guarda() {
  [ ! -e "$1" ] || return 0
  cat > "$1.novo"
  chmod 400 "$1.novo"
  chown "$2" "$1.novo"
  mv "$1.novo" "$1"
}

BANCO=999 KEYCLOAK=1000 JAVA=10001 GO=65532 # quem roda cada programa: o usuário que está na imagem dele
for qual in administrador central sala_pedidos sala_reembolsos; do nova | guarda "/segredos/banco/$qual" $BANCO; done
nova | guarda /segredos/keycloak/administrador $KEYCLOAK

guarda /segredos/central/spring.datasource.password $JAVA < /segredos/banco/central
guarda /segredos/sala-reembolsos/spring.datasource.password $JAVA < /segredos/banco/sala_reembolsos
printf 'postgres:5432:sala_pedidos:sala_pedidos:%s\n' "$(cat /segredos/banco/sala_pedidos)" | guarda /segredos/sala-pedidos/pgpass $GO
