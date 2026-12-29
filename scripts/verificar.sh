#!/usr/bin/env bash
# Regras de código, testes e cobertura mínima, em cada parte do projeto.
# Uso: scripts/verificar.sh [pasta]     sem pasta, confere todas
set -uo pipefail
source "$(dirname "${BASH_SOURCE[0]}")/partes.sh"
cd "$(git rev-parse --show-toplevel)" || exit 1

MINIMO=8000 # 80% das linhas, combinado na seção 8 do SPEC
# Comentário que manda a ferramenta ignorar um trecho esconde o problema em vez de resolver.
SILENCIA='eslint-disable|@ts-(ignore|nocheck|expect-error)|# *noqa|type: *ignore|//nolint|pragma warning disable|SuppressMessage|SuppressWarnings\("PMD|NOPMD|rubocop: *(disable|todo)|lizard forgive|CPD-OFF|nosemgrep|(c8|v8|istanbul) ignore|pragma: no cover|:nocov:|ExcludeFromCodeCoverage'
erros=0

confere() { # <pasta> <linguagem>
  local pasta=$1 linguagem=$2 inicio=$SECONDS total ruim=0
  # A exceção é uma linha que o Entity Framework (C#) põe sozinho nas migrações.
  if git ls-files -z --cached --others --exclude-standard -- "$pasta" ":!*.md" ":!*lock*" | xargs -0 grep -nIE "$SILENCIA" 2>/dev/null |
    grep -v '/Migrations/.*pragma warning disable 612, 618$'; then
    echo "FALHOU: $pasta: as linhas acima mandam a ferramenta ignorar um problema. Corrija a causa. Se for falso positivo, quem decide é o dono."
    ruim=1
  fi
  passo "$pasta: quem pode chamar quem" fronteiras "$pasta" "$linguagem" || return 1
  passo "$pasta: baixar dependências" na_parte "$pasta" "$linguagem" preparar || return 1
  passo "$pasta: banco de dados" bancos_vazios teste "$pasta" || return 1
  passo "$pasta: regras e testes" com_bancos teste "$pasta" na_parte "$pasta" "$linguagem" tudo || return 1
  total=$(na_parte "$pasta" "$linguagem" cobertura)
  if ! [[ $total =~ ^[0-9]+$ ]]; then
    echo "FALHOU: $pasta: não consegui medir a cobertura. Algum teste rodou?"; return 1
  fi
  printf '%s (%s): testes ok, cobertura de %d,%02d%%, %ds\n' "$pasta" "$linguagem" $((total / 100)) $((total % 100)) $((SECONDS - inicio))
  if [ "$total" -lt $MINIMO ]; then
    echo "FALHOU: $pasta: a cobertura mínima é $((MINIMO / 100))%."; return 1
  fi
  return $ruim
}
cada_parte confere "${1:-}" || erros=1

if [ $erros -eq 0 ] && [ -z "${1:-}" ]; then "$ESTEIRA_SCRIPTS/contrato.sh" || erros=1; fi

registra verificar "${1:-tudo}"
if ! partes | cut -f1 | grep -qxF "${1:-$(partes | cut -f1 | head -1)}"; then
  [ -z "${1:-}" ] || { echo "Não existe a parte $1 em partes.json."; exit 1; }
  echo "O projeto ainda não tem código: partes.json está vazio."
fi
exit $erros
