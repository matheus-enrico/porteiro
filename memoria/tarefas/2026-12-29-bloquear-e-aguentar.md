# Parte 3: bloquear e aguentar

- Mexeu num prazo do banco ou no número de conexões? Rode `CargaTests` com o computador ocupado: com ele livre, a fila por conexão não aparece. `FalhasTests` guarda o outro lado, os 5 segundos.
- Cada configuração diferente de teste abre outra aplicação, com as conexões dela. A suíte já usou 122 das 200 do PostgreSQL: por isso `minimum-idle` é 10.
- `SPRING_DATASOURCE_HIKARI_CONNECTION_TIMEOUT` no ambiente impede a `central` de ligar ("pool is sealed"). Mude em `application.properties`.
- Para parar o banco num teste, use `BancoNoMeio`, e para o Keycloak, `KeycloakDeMentira`. Os contêineres da esteira são de todos.
- Nos roteiros, só o `rui` é bloqueado (`_bloqueio.sh` e `_solta.sh`). Só dá para bloquear quem já fez uma chamada.
- Rota nova do painel que muda algo passa por `lib/servidor/pedido.ts`: ele confere a origem, o id e o corpo.
- O limite de buscas de chaves da Nimbus lança `RateLimitReachedException`, que o Spring trata como "login fora do ar" (503). Por isso `ChavesDoKeycloak` a pega: mexeu ali? Rode `CrachasForjadosTests` e `FalhasTests`.
- Ação nova que grava no banco precisa deixar "falhou" quando ele a desfaz: no painel, ponha a rota em `ErrosController.guarda`; nas IAs, `FalhaService.vigia` já faz. A linha se grava fora da transação da ação.
- Ligada a [[tarefas/2026-12-29-aprovar]].
