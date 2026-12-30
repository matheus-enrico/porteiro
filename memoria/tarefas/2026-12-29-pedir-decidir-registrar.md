# Parte 1: pedir, decidir e registrar

- Quem executa uma ação pega a trava `pg_advisory_xact_lock_shared(1,0)`. O bloqueio pega a exclusiva `(1,0)`: é ela que garante "ou terminou antes, ou não acontece".
- Ordem das travas: ação, pessoa, linha do pedido. Aprovar segue a mesma, e a solicitação vem por último, ou duas transações se prendem.
- O `postgres` da esteira é superusuário e ignora GRANT: tabela nova precisa de grant para `porteiro_central`, e o que não pode mudar precisa de gatilho.
- O Claude Code pede `offline_access` se o Keycloak o anunciar, e o login quebra. Por isso o escopo existe no realm com o anúncio desligado.
- No Next, página e rota são pacotes separados: o que é da memória do servidor fica no `globalThis`.
- `loading.tsx` ou Suspense no histórico faria o 403 sair como 200.
- `scripts/verificar.sh` e `produto.sh` rodam `npm ci`: não rode vitest ao mesmo tempo.
