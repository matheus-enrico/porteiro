# Keycloak: login, tokens e permissões

O Keycloak da esteira é de teste. Sobe vazio, e a cada conferência o realm é montado do zero a partir de `keycloak/realm.json`, que entra no PR. O nome do realm quem dá é a esteira. No Docker Compose, o mesmo arquivo monta o realm `porteiro`, uma vez só: mudou `realm.json`, só `docker compose down -v` o relê.

## O que chega à parte que tem `keycloak` em `usa`
- `KEYCLOAK_ISSUER`: o endereço do realm, que é o `iss` dos tokens. No Spring, já vai também para a propriedade `issuer-uri`.
- `URL_<PASTA>` dela mesma: o endereço pelo qual os outros a chamam, e para quem o token tem de ter sido feito.

No `realm.json`, escreva `${URL_<PASTA>}` no lugar de um endereço: a esteira troca pelo certo, que muda de uma conferência para outra.

## Neste projeto é diferente
O que vem abaixo é o geral. Aqui, por decisão (`docs/DECISOES.md`, parte 1):
- A chave da pessoa é o `preferred_username`, e não o `sub`.
- O `aud` vale pelo endereço ou pelo `clientId` (`central-mcp`, `central-painel`), e o `azp` também é conferido.
- As IAs entram pela `entrada`: o `resource_url` de `central-mcp` é `${URL_ENTRADA}/mcp`. O nome do cliente continua o antigo.
- Nenhum cliente aceita senha direto: o crachá para roteiro sai de `roteiros/_cracha.sh`.
- `bia` não tem equipe. Para provar que uma pessoa não vê o que é da outra, use `bruno` e `marta`.

## Regras
- Só existe ali usuário inventado. `ana` e `bia` (a senha é o nome) servem para provar que uma não vê o que é da outra.
- Quem confere o token é cada servidor: assinatura, `iss`, validade, `aud` e escopo. Sem conferir o `aud`, vale ali um token feito para outro sistema.
- O escopo diz o que o programa pode pedir. De quem é cada dado, quem confere é o código, pelo `sub` do token e nunca por um id que veio no pedido.
- Todo cliente leva `defaultClientScopes: ["basic", "profile"]`. É o `basic` que põe o `sub` no token: sem ele, não dá para saber quem pediu.
- Teste cada recusa: sem token, vencido, de outro `aud`, sem o escopo, e `ana` pedindo o que é de `bia`.

## A tela de login
É a primeira que a pessoa vê, e a do Keycloak vem em inglês, com outra cara. No `realm.json`: `displayName`, `internationalizationEnabled: true`, `supportedLocales` e `defaultLocale: "pt-BR"`. As cores e a letra de `docs/DESIGN.md` vão em `keycloak/tema/login/`: um `theme.properties` com `parent=keycloak.v2`, `import=common/keycloak` e `styles=css/styles.css css/projeto.css`, e o CSS em `resources/css/projeto.css`. Quem instala a pasta e a escolhe é `scripts/servicos.sh`, na esteira, e `keycloak/Dockerfile`, no Docker Compose. Só CSS: copiar o HTML do Keycloak quebra quando ele muda. Confira no claro, no escuro, no celular e com a senha errada.

## Cliente novo
- Programa que abre a tela de login: `publicClient: true`, `standardFlowEnabled: true` e o atributo `pkce.code.challenge.method: S256`.
- Para os testes pegarem token sem tela, um cliente à parte, com `directAccessGrantsEnabled: true`: `POST $KEYCLOAK_ISSUER/protocol/openid-connect/token` com `grant_type=password`, `client_id`, `username`, `password` e `scope`.

## Token que só vale num servidor (Resource Indicators)
Está ligado, mas ainda é experimental no Keycloak. Precisa dos dois lados:
1. O servidor é um cliente com o atributo `resource_url`, por exemplo `${URL_BANCO}/mcp`.
2. Quem pede o token tem um `protocolMapper` do tipo `oidc-audience-mapper`, com `included.client.audience` igual ao `clientId` do servidor e `access.token.claim: "true"`.

Com `resource=<esse endereço>` no pedido, o `aud` é o endereço. Outro endereço, ou uma barra a mais no fim, dá `invalid_target`. Sem `resource`, o `aud` é o `clientId`, e o servidor tem de recusar.
