# Porteiro de IA

Quando uma IA age em nome de uma pessoa, o Porteiro confere quem é, aplica as regras da empresa e registra tudo.
Se a regra pedir, uma pessoa aprova antes, no painel. Cada reembolso é pago uma vez só.
Esta primeira versão funciona numa loja inventada: IAs consultam pedidos e pedem reembolsos.

| Parte | O que faz | Endereço |
|---|---|---|
| `entrada` (Go) | A porta das IAs, por MCP: confere o crachá e a frequência | `http://localhost:8089/mcp` |
| `central` (Java) | Regras, reembolsos e histórico | `http://localhost:8080` |
| `painel` (Next.js) | Telas de aprovações, histórico e bloqueios | `http://localhost:3000` |
| Keycloak | Login | `http://localhost:8180` |

## Como ligar

    scripts/aplicacao.sh subir
    scripts/aplicacao.sh reiniciar   # guarda os dados do banco
    scripts/aplicacao.sh parar

Precisa de Docker, Java 25, Maven, Node.js e `jq`. O script liga também o PostgreSQL e o Keycloak de teste, e cada `subir` começa com o banco vazio.
Se tudo roda numa sandbox, publique as portas 3000, 8089 e 8180 para abrir o painel no seu computador.

Fora da esteira, as variáveis de cada parte estão em `.env.example`.

## Como usar

Todas as pessoas são inventadas, e a senha é o próprio nome.

| Pessoa | Equipe | O que pode |
|---|---|---|
| `ana` | suporte | Consultar pedidos, pela IA |
| `bruno`, `marta`, `rui` | gerência | Consultar e reembolsar, pela IA |
| `elisa` | direção | Aprovar e negar, no painel |
| `carla` | auditoria | Ver o histórico, no painel |
| `diego` | segurança | Bloquear e desbloquear, no painel |

### Pelo Claude Code

    claude mcp add --transport http --client-id claude-code --callback-port 33418 porteiro http://localhost:8089/mcp

Depois, use `/mcp` dentro do Claude Code para entrar como `bruno`, e peça: "reembolse 300 € do pedido 120, produto com defeito".

### Pelo terminal

`roteiros/_chama.sh` faz a mesma chamada que a IA faria:

    export URL_ENTRADA=http://localhost:8089 URL_PAINEL=http://localhost:3000
    roteiros/_chama.sh bruno reembolsar_pedido '{"pedido":"120","valor":"50.00","motivo":"Produto com defeito","id":"leia-1"}'
    roteiros/_chama.sh bruno reembolsar_pedido '{"pedido":"120","valor":"300.00","motivo":"Produto com defeito","id":"leia-2"}'

A resposta vem dentro de um envelope do MCP. O texto dela, com o banco recém-criado:

    {"resultado":"concluído","mensagem":"Reembolso de 50,00 € do pedido 120 feito."}
    {"resultado":"aguardando","mensagem":"Passa de 200,00 € no pedido. Uma pessoa precisa aprovar no painel. Nada foi pago ainda.","solicitacao":"7615c36f-…","venceEm":"2026-12-30T02:09:15.069718Z"}

Agora entre em `http://localhost:3000` como `elisa` e aprove. Depois, como `carla`, veja o caminho inteiro no histórico.

### Mudar as regras

Limites, equipes, IAs, aprovadores, prazos e telas ficam em `central/politicas.yaml`. Mude e rode `scripts/aplicacao.sh reiniciar`. Com um erro no arquivo, a `central` não inicia e diz qual campo está errado.

## Testar

    scripts/verificar.sh    # testes, cobertura e contrato entre as partes
    scripts/produto.sh      # usa o produto por fora: roteiros, telas, tempos e ataques

As medidas estão em `docs/RELATORIO.md`.

## Limites conhecidos

- **Só para demonstração local.** O Keycloak e o PostgreSQL dos scripts são de teste, sem senha de verdade.
- **Uma cópia de cada programa.** A frequência de chamadas e as sessões do painel ficam na memória. Reiniciar o painel pede novo login.
- **O identificador da IA pode ser imitado** por outro programa. A garantia forte é a pessoa.
- **Mudar alguém de equipe leva até 5 minutos para valer.** Para cortar na hora, use o bloqueio.
- **Só dá para bloquear quem já apareceu no Porteiro.** Quem nunca entrou se impede no Keycloak.
- **O Safari pode recusar o cookie em `http://localhost`.** Use Chrome ou Firefox.
- **A tela de login aparece com as cores do Keycloak**, em português. O tema está em `keycloak/tema/`, mas falta o script que o instala (`docs/DECISOES.md`, Conserto do PR 1).
- **Com um ano de histórico, filtrar por IA e ferramenta juntas pode passar de 1 segundo** se o computador estiver ocupado.
- **O Codex só foi testado com chamadas imitadas**, e não com o programa de verdade.

A lista completa está em `docs/DECISOES.md`, e o que vem depois, em `docs/PROXIMAS.md`.
