# O avaliador e o assistente no Docker

- Caso novo entra em `assistente/testes/avaliador/casos.py`. Escreva-o de um jeito que o modelo de demonstração entenda, ou ele fica fora da conta de `provas/avaliador.sh`.
- Tudo o que o avaliador mesmo pede à `central` entra no histórico. Faça antes de `marco`, ou conta como se fosse do assistente.
- Mudou `central/politicas.yaml`? Mude igual em `provas/politicas-da-medicao.yaml`: um teste do `assistente` cobra.
- `testes/estragado.py` põe um modelo de mentira no lugar de `/modelo`, com todo o resto de verdade. Serve para provar qualquer comportamento ruim do modelo.
- No Docker, o `painel` só escuta na rede `fora`. Programa que precise chamá-lo por dentro não o acha.
- "No space left on device" ao subir o Docker Compose aqui: o disco do Docker tem 10 GB, e cada cópia do projeto ocupa quase 1. Apague as imagens da cópia ao terminar.
- Ver também [[tarefas/2026-12-31-o-assistente]] e [[tarefas/2026-12-30-tudo-com-um-comando]].
