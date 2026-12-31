#!/usr/bin/env bash
# Gasta alguns tokens como Bruno e entra como Carla.
set -euo pipefail
aqui=$(dirname "$0")
"$aqui/_conversa.sh" bruno olá > /dev/null
"$aqui/_entrar.sh" carla
