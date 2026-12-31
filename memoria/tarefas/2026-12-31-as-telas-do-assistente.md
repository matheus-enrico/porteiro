# As telas do assistente e dos gastos

- Nas respostas do painel, `mensagem` é a frase para a pessoa: `lib/navegador.ts` a lê em toda resposta. Um objeto com esse nome vira "Sistema fora do ar". Por isso a do assistente se chama `respondida`.
- Nada que leve a `/assistente` pode ser `Link` nem `router.push`: o caminho pode passar pelo Keycloak, em outro endereço.
- Visitar qualquer tela como alguém bloqueado acaba com a sessão dele. Por isso `roteiros/_entrar.sh` busca o crachá em `/assistente/entrar`, que não fala com a `central`.
- Cada crachá se renova com o seu identificador (`client_id`). Trocar um pelo outro faz o Keycloak recusar, e a sessão acaba.
- Ver também [[tarefas/2026-12-31-o-assistente]].
