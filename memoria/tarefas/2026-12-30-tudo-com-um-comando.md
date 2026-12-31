# Tudo com um comando

- Programa novo ou endereço novo no Docker: pergunte se quem usa é a pessoa (o de fora, com `localhost`) ou outro programa (o nome do serviço). Crachá e login usam sempre o de fora; buscar chave, sempre o de dentro.
- `createrole_self_grant` em `compose/bancos.sh` é o que deixa a migração usar o papel que ela mesma cria. Sem ele, `SET ROLE` falha só no Docker: na esteira o dono é superusuário.
- Porta 8180 ocupada pelo Keycloak da esteira? `PORTA_KEYCLOAK=8181`, no `up`, no `down` e na prova.
- `scripts/rodar.sh entrada go test ./...` sem `-skip '^Test(Contrato|Evals)'` falha: os de contrato precisam do projeto no ar.
- Índice que o banco ignora: veja no `EXPLAIN` quantas linhas ele espera. Colunas que andam juntas pedem `CREATE STATISTICS`.
- Ver também [[tarefas/2026-12-30-a-entrada]].
