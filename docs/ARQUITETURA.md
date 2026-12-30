# Arquitetura, com a entrega 2

## Quem fala com quem
```
IA --crachá da IA--> entrada --crachá da IA + prova--> central  POST /mcp
navegador --cookie de sessão--> painel --crachá do painel--> central  /api/*
central --prova--> sala-pedidos  GET /pedidos/{numero}
central --prova--> sala-reembolsos  POST /pagamentos  e  /pagamentos/{id}/encerrar
entrada --prova--> central  GET /interno/regras, POST /interno/recusas
entrada, central e painel --> Keycloak      central, sala-pedidos e sala-reembolsos --> cada uma o seu banco
```
O navegador nunca fala com a `central`. As salas não falam entre si nem com o Keycloak. Da `central`, só buscam a chave pública.

## De quem é cada dado
- `sala-pedidos`: os pedidos da loja. Só lê.
- `sala-reembolsos`: os pagamentos feitos e os ids encerrados. Só lê e insere.
- `central`: os pagamentos que mandou fazer, solicitações, bloqueios e histórico. As regras vêm de `politicas.yaml`, lido ao iniciar.
- `entrada`: na memória, a frequência por pessoa e IA, as recusas ainda não mandadas e o último limite recebido.
- `painel`: só as sessões, na memória. Keycloak: pessoas, senhas, equipes e identificadores das IAs.

## Crachá e prova
O crachá diz quem é a pessoa e a IA. O das IAs serve só em `/mcp`; o do painel, só em `/api/*`. Destino: o endereço de `/mcp` da `entrada` ou `central-mcp`.
A prova diz que programa está chamando. JWT ES256 de 30 segundos, no cabeçalho `X-Prova`, com `iss` (quem chama), `aud` (para quem) e `exp`. A chave nasce com o processo.
Quem recebe busca a chave em `/interno/chaves` do endereço configurado, guarda pelo `kid` e só busca de novo diante de um `kid` desconhecido, no máximo 2 vezes a cada 30 segundos: sem isso, provas inventadas viram um ataque à `central`. A `central` reiniciou, a chave mudou, e a chamada seguinte tem de funcionar.

## A ordem de uma chamada
1. `entrada`: tamanho, crachá, frequência. 2. `central`: prova, crachá, bloqueios, regras, dados. 3. Reembolso: pergunta o pedido à `sala-pedidos`, sem transação aberta.
4. **Transação 1:** trava a pessoa e o pedido (o número, porque a linha não está mais aqui), segura a trava de ação, lê os bloqueios, procura o id único, soma o que está em andamento, pago e aberto, decide e grava "permitido" com o pagamento "em andamento".
5. **Transação 2:** segura de novo a trava de ação, relê os bloqueios, chama a sala por até 1,5 segundo e grava o resultado. Bloqueou entre a 1 e a 2? Não chama: "falhou", e o valor sai da conta.
A trava de ação é a de hoje: as ações a dividem entre si, e quem bloqueia a pede só para si. Assim o bloqueio espera as duas transações em curso, e nenhuma solicitação ou pagamento nasce depois dele.
A transação 2 prende uma conexão durante a chamada: há um teto de chamadas por sala ao mesmo tempo, menor que o número de conexões. Acima dele, a chamada espera até 0,5 segundo **sem** prender conexão, e só então responde "tente de novo". É isso que impede uma sala lenta de parar o resto.
Ao repetir, o valor do pedido já conhecido é reaproveitado: esclarecer (1,5 s) e pagar (1,5 s) cabem nos 4,5 segundos da `entrada`.

## Pagamento sem resposta
| Estado do pagamento na `central` | Vira | Quando |
|---|---|---|
| em andamento | pago | a sala respondeu "pago", ao pagar ou ao encerrar |
| em andamento | não pago | a sala respondeu "encerrado", 409 ou 422, ou houve bloqueio antes de chamar |
Esclarecer (a rotina ou a repetição) só mexe em pagamento sem resposta há mais de 5 segundos: antes, ele pode estar a caminho. Só a resposta da sala decide. Tempo esgotado, erro 5xx e conexão caída não dizem nada: continua em andamento e contando nos limites.
Depois do primeiro envio, a `central` nunca mais manda pagar aquele id, só encerrar. Pagar e encerrar ao mesmo tempo: na sala, vale quem inserir primeiro, porque o id é único na tabela.
Um envio atrasado, que chega depois de encerrado, recebe 409. Duas cópias da rotina, ou a rotina e a IA que repete, podem encerrar juntas: o resultado entra no histórico uma vez.

## Aprovar
Transação 1: trava a solicitação, o pedido e a pessoa, confere situação, prazo, bloqueios, regras e soma, e grava "aprovado", com o pagamento em andamento. Transação 2: a mesma de cima. Não pago: a solicitação volta a aguardar, vence ou é cancelada, conforme o SPEC 4.5, e uma nova aprovação cria outro pagamento.

## Quando algo falha
| Falha | O que acontece |
|---|---|
| `central` parada | A `entrada` responde 503 e guarda as recusas. O painel diz "sistema fora do ar" |
| `sala-pedidos` parada | Consultar e pedir reembolso respondem "tente de novo". Aprovar também, porque o valor do pedido vem dela |
| `sala-reembolsos` parada | Consultar funciona. Reembolso fica em andamento até ela voltar |
| Banco da `central` parado | Nenhuma ação. Resposta em até 5 segundos |
| Keycloak parado | Ninguém novo entra. Crachá válido segue até vencer |

## Docker Compose
Um PostgreSQL, com três bancos, três usuários e `max_connections` acima da soma das conexões dos três programas. Redes: uma só para `central` e `sala-pedidos`, outra só para `central` e `sala-reembolsos`, e uma de cada programa com o banco. As das salas são `internal`. As senhas nascem num passo que roda uma vez e chegam por arquivo, num volume de cada programa.
O navegador e os programas veem o Keycloak por endereços diferentes: o emissor continua `http://localhost:8180`, e os programas buscam chaves e tokens pelo endereço de dentro.
As imagens de base são as listadas em `docs/imagens.txt`, fixadas pelo resumo (`@sha256`). A máquina onde se constrói já as tem, e não baixa outras.

## O que não fazer
- Chamar a sala antes de gravar a decisão, ou dentro da transação que decide.
- Tratar demora como "não pago", ou mandar pagar de novo com outro id sem encerrar o primeiro.
- Guardar bloqueios ou somas na memória. Decidir permissão no `painel`, na `entrada` ou numa sala.
- Senha fixa entre programas, mesmo "de teste".
