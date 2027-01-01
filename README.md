# Porteiro de IA

Quando uma IA age em nome de uma pessoa, o Porteiro confere quem é, aplica as regras da empresa e registra tudo.
Se a regra pedir, uma pessoa aprova antes, no painel. Cada reembolso é pago uma vez só.
Esta versão funciona numa loja inventada: IAs consultam pedidos e pedem reembolsos.

| Parte | O que faz | Endereço |
|---|---|---|
| `entrada` (Go) | A porta das IAs, por MCP: confere o crachá e a frequência | `http://localhost:8090/mcp` (8089 com `scripts/aplicacao.sh`) |
| `central` (Java) | Regras, aprovações e histórico | só por dentro |
| `sala-pedidos` (Go) e `sala-reembolsos` (Java) | Consultam e pagam, a mando da `central` | só por dentro |
| `assistente` (Python) | A IA que vem com o projeto. Usa as ferramentas pela `entrada`, como qualquer outra | só por dentro, pelo painel |
| `painel` (Next.js) | Telas do assistente, aprovações, histórico, bloqueios, gastos e regras | `http://localhost:3000` |
| Keycloak | Login | `http://localhost:8180` |

## Como ligar

Só com Docker (28 ou mais novo), numa cópia do repositório:

    docker compose up

A primeira vez constrói tudo e leva alguns minutos. Depois, leva menos de um. As senhas do banco e do Keycloak nascem sozinhas, diferentes em cada computador.

| Para | Endereço |
|---|---|
| As IAs | `http://localhost:8090/mcp` |
| O painel | `http://localhost:3000` |
| O login (Keycloak) | `http://localhost:8180` |

    docker compose down      # para, e guarda os dados
    docker compose down -v   # para, e apaga tudo, inclusive as senhas
    provas/compose.sh        # com tudo no ar, confere portas, senhas e isolamento (precisa de jq, curl e python3)
    docker compose exec keycloak cat /segredos/administrador   # a senha do usuário "administrador" do Keycloak

- **Já tinha ligado uma versão sem o assistente?** Rode `docker compose down -v` antes, que apaga os dados. O Keycloak só lê as pessoas e as IAs na primeira vez, e sem isso ninguém entra no assistente.
- **Porta ocupada?** `PORTA_ENTRADA`, `PORTA_PAINEL` e `PORTA_KEYCLOAK` trocam as de fora. Use o mesmo valor sempre, inclusive em `down` e na prova. Trocar depois da primeira vez pede `docker compose down -v`, porque o Keycloak guarda os endereços.
- **Atrás de um intermediário (proxy)?** Construa antes com `docker compose build --build-arg HTTPS_PROXY --build-arg HTTP_PROXY --build-arg JAVA_TOOL_OPTIONS`.

### O modelo do assistente

Sem chave nenhuma, o assistente responde com um **modelo de demonstração**, e nada sai do computador. Ele só entende frases parecidas com estas: "qual a situação do pedido 120?", "reembolse 50 € do pedido 120, veio com defeito" e "e aquele reembolso?". Para usar o Gemini, ponha a chave no arquivo `chave/gemini`, que o Git ignora, e reinicie a `entrada`, a única que a lê:

    printf '%s' 'a sua chave' > chave/gemini
    docker compose restart entrada

- **Com a chave, a conversa e as respostas das ferramentas vão ao Google**, que no plano grátis pode usá-las para melhorar os produtos dele. Use só dados inventados.
- Para voltar ao modelo de demonstração, apague o arquivo e reinicie a `entrada`. `GEMINI_MODELO` troca o modelo.
- No Linux, a `entrada` precisa conseguir ler o arquivo: `chmod 644 chave/gemini`.

### Para desenvolver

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
| `ana` | suporte | Consultar pedidos, pela IA ou pelo assistente |
| `bruno`, `marta`, `rui`, `vera` | gerência | Consultar e reembolsar, pela IA ou pelo assistente, ver os gastos e propor mudanças das regras |
| `elisa` | direção | Aprovar e negar reembolsos e mudanças das regras, no painel |
| `carla` | auditoria | Ver o histórico e os gastos, no painel |
| `diego` | segurança | Bloquear e desbloquear, e aprovar mudanças das regras, no painel |

### Pelo assistente

Entre em `http://localhost:3000` como `bruno` e escreva: "reembolse 50 € do pedido 120, veio com defeito". A tela separa o que a IA escreveu do que o Porteiro fez.

### Pelo Claude Code

    claude mcp add --transport http --client-id claude-code --callback-port 33418 porteiro http://localhost:8090/mcp

Se você ligou com `scripts/aplicacao.sh`, a porta é a 8089. Depois, use `/mcp` dentro do Claude Code para entrar como `bruno`, e peça: "reembolse 300 € do pedido 120, produto com defeito".

### Pelo terminal

`roteiros/_chama.sh` faz a mesma chamada que a IA faria:

    export URL_ENTRADA=http://localhost:8090 URL_PAINEL=http://localhost:3000
    roteiros/_chama.sh bruno reembolsar_pedido '{"pedido":"121","valor":"50.00","motivo":"Produto com defeito","id":"leia-1"}'
    roteiros/_chama.sh bruno reembolsar_pedido '{"pedido":"121","valor":"300.00","motivo":"Produto com defeito","id":"leia-2"}'

A resposta vem dentro de um envelope do MCP. O texto dela, se ninguém ainda mexeu no pedido 121:

    {"resultado":"concluído","mensagem":"Reembolso de 50,00 € do pedido 121 feito."}
    {"resultado":"aguardando","mensagem":"Passa de 200,00 € no pedido. Uma pessoa precisa aprovar no painel. Nada foi pago ainda.","solicitacao":"67ea3990-…","venceEm":"2026-12-31T22:08:04.955330Z"}

Agora entre em `http://localhost:3000` como `elisa` e aprove. Depois, como `carla`, veja o caminho inteiro no histórico.

### Mudar as regras

Limites, prazos, equipes, IAs, quem aprova e quem abre cada tela mudam na tela **Regras** do painel, com duas pessoas:

1. Entre como `bruno`, abra "Regras" e clique em "Propor mudança". Mude os valores, confira a lista em "Ver e enviar" e escreva o motivo.
2. Entre como `elisa` ou `diego`, abra "Regras" e aprove. A mudança vale na chamada seguinte, sem reiniciar nada. A frequência leva até 30 segundos.

Ninguém aprova a própria proposta, e tudo fica no histórico. Reiniciar mantém o que foi aprovado.

As regras começam em `central/politicas.yaml`. O fuso, quem abre a tela de regras e quem as aprova só mudam nesse arquivo. Edite e rode `docker compose restart central` (ou `scripts/aplicacao.sh reiniciar`): quando o conteúdo do arquivo muda, ele **passa na frente do que foi mudado na tela** e cancela a proposta aberta. Com um erro no arquivo, a `central` não inicia e diz qual campo está errado.

**Saída de emergência.** Se uma mudança feita na tela estragou algo, volte às regras do arquivo, mesmo que ele não tenha mudado:

    REGRAS_DO_ARQUIVO=sim docker compose up -d --wait central
    docker compose up -d --wait central       # logo depois, sem a variável

O segundo comando importa: com ela ligada, cada início da `central` desfaz o que foi aprovado na tela. Fora do Docker, é `REGRAS_DO_ARQUIVO=sim scripts/aplicacao.sh reiniciar`, e depois o mesmo comando sem ela.

## Testar

    scripts/verificar.sh    # testes, cobertura e contrato entre as partes
    scripts/produto.sh      # usa o produto por fora: roteiros, telas, tempos e ataques

    provas/avaliador.sh     # o assistente em 20 tarefas e 20 ataques, com o modelo de demonstração, sem gastar nada
    provas/avaliador.sh estragados   # prova que o avaliador reprova dois assistentes quebrados de propósito

Com o Gemini, quem mede é `esteira evals`, porque usa a chave do dono. As medidas estão em `docs/RELATORIO.md`.

## Limites conhecidos

- **Só para demonstração local.** Sem HTTPS, e com pessoas inventadas cuja senha é o nome. O Keycloak e o PostgreSQL de `scripts/` são de teste e não têm senha de verdade; os do Docker Compose têm.
- **Uma cópia de cada programa.** A frequência de chamadas, as sessões do painel e as conversas do assistente ficam na memória. Reiniciar o painel pede novo login, e reiniciar o `assistente` apaga as conversas.
- **O assistente ainda não foi medido com o Gemini.** Os números de `docs/RELATORIO.md` são do modelo de demonstração.
- **O modelo de demonstração segue uma lista de expressões, e não compreende.** Uma frase torta pode enganá-lo: ele ignora o sinal de "-50 €" e, com dois reembolsos numa frase, faz só o primeiro. As regras do Porteiro valem do mesmo jeito, e a tela mostra o que foi feito.
- **Repetir um pedido de reembolso ao assistente pode pagar outro.** Cada mensagem nova é um pedido novo, dentro dos limites. Só o que ficou sem resposta é reconhecido, e reiniciar o `assistente` apaga isso também.
- **Com a `sala-reembolsos` parada, cada reembolso tentado conta no limite do dia** até ela voltar e dizer se pagou.
- **`docker compose down -v` deixa para trás um volume sem nome e vazio.** Não tem dado nem senha.
- **O identificador da IA pode ser imitado** por outro programa. A garantia forte é a pessoa.
- **Mudar alguém de equipe leva até 5 minutos para valer.** Para cortar na hora, use o bloqueio.
- **Cabe uma proposta de regras aberta por vez**, e fechar a aba antes de enviar apaga o que foi escrito.
- **A regra nova não desfaz o que já foi decidido.** Um reembolso pago antes da mudança continua pago.
- **Só dá para bloquear quem já apareceu no Porteiro.** Quem nunca entrou se impede no Keycloak.
- **O Safari pode recusar o cookie em `http://localhost`.** Use Chrome ou Firefox.
- **O Codex só foi testado com chamadas imitadas**, e não com o programa de verdade.

A lista completa está em `docs/DECISOES.md`, e o que vem depois, em `docs/PROXIMAS.md`.
