# Arquitetura da primeira versão

## Quem fala com quem
```
Claude Code --crachá da IA--> central  POST /mcp
navegador --cookie de sessão--> painel --crachá do painel--> central  /api/*
central --> PostgreSQL        painel e central --> Keycloak (localhost:8180)
```
O navegador nunca fala com a `central`. A `central` nunca fala com o `painel`.

## De quem é cada dado
- `central`: pedidos, reembolsos, solicitações, bloqueios e histórico. É a única que usa o banco. As regras vêm de `politicas.yaml`, lido ao iniciar.
- `painel`: só as sessões, na memória, com o crachá e o que o renova. Nada disso vai ao navegador. Reiniciar pede novo login.
- Keycloak: pessoas, senhas, equipe de cada uma e os identificadores das IAs.

## Crachás
| Quem pede | Para quem é feito | Onde serve |
|---|---|---|
| IA (`claude-code`, `codex`), cliente público com PKCE | `central`, para MCP | só em `/mcp` |
| `painel`, cliente com PKCE | `central`, para o painel | só em `/api/*` |

A `central` confere assinatura, emissor, destino, prazo, equipe e qual cliente pediu. Um crachá no lugar errado recebe 403; inválido, 401.
O destino vem do mapeador de audiência do Keycloak: o suporte dele a "resource indicators" ainda é experimental.

## A ordem de uma chamada em /mcp
1. Tamanho do corpo e crachá. 2. Frequência. 3. Bloqueios, lidos do banco nesta hora, para recusar cedo. 4. Regras da equipe e da IA. 5. Dados da chamada.
6. Numa transação só: trava o pedido e a pessoa, lê os bloqueios de novo, procura o id único, soma os reembolsos e as solicitações abertas e no prazo, decide, grava a decisão e, se for direto, paga e grava o resultado.

Decisão, pagamento e resultado moram no mesmo banco: ou entra tudo, ou não entra nada. As ferramentas ficam separadas das regras, porque a execução
sairá para outro programa na entrega 2, e aí "permitido" sem resultado passa a poder acontecer. A tela já trata esse caso.

## Aprovar
Numa transação só: trava a solicitação, o pedido e a pessoa, confere situação, prazo, bloqueios, regras de agora e soma, grava "aprovado", paga e grava "concluído".
Bloquear usa a mesma trava, que tem de valer também para bloqueio de IA e de ferramenta: nada termina no meio de um bloqueio.
Toda rota `/api` confere se a pessoa está bloqueada. Uma rotina marca as vencidas a cada minuto, mas quem decide é o prazo, e não a rotina.

## Quando algo falha
| Falha | O que acontece |
|---|---|
| Banco parado | Nenhuma ação. Resposta em até 5 segundos |
| Keycloak parado | Ninguém novo entra. Crachá válido segue até vencer, com as chaves já guardadas |
| `central` parada | O painel diz "sistema fora do ar" em até 5 segundos. Nada aparece como feito |
| Regras inválidas | A `central` não inicia e diz o campo |

## O que não fazer
- Pagar antes de gravar a decisão, ou em transação separada.
- Guardar bloqueios ou somas na memória: com duas cópias da `central`, ela erraria.
- Decidir permissão no `painel`: ele só esconde o botão; quem recusa é a `central`.
