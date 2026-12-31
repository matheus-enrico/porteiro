# Arquitetura, com a tela de regras

## Quem fala com quem
```
IA --crachá da IA--> entrada --crachá da IA + prova--> central  POST /mcp
navegador --cookie de sessão--> painel --crachá do painel--> central  /api/*
central --prova--> sala-pedidos  GET /pedidos/{numero}
central --prova--> sala-reembolsos  POST /pagamentos  e  /pagamentos/{id}/encerrar
entrada --prova--> central  GET /interno/regras, POST /interno/recusas
painel --crachá da pessoa para o assistente--> assistente  /conversa
assistente --crachá da pessoa--> entrada  POST /mcp, como qualquer IA
assistente --crachá da pessoa + prova--> entrada  POST /modelo
entrada --prova + crachá da pessoa--> central  POST /interno/gastos   e, só com a prova, /interno/gastos/{id}/acertar
entrada --chave--> Gemini, ou o modelo de demonstração, dentro dela mesma
entrada, central, painel e assistente --> Keycloak      central, sala-pedidos e sala-reembolsos --> cada uma o seu banco
```
O navegador nunca fala com a `central` nem com o `assistente`. As salas não falam entre si nem com o Keycloak. Da `central`, só buscam a chave pública.

## De quem é cada dado
- `sala-pedidos`: os pedidos da loja. Só lê.
- `sala-reembolsos`: os pagamentos feitos e os ids encerrados. Só lê e insere.
- `central`: os pagamentos que mandou fazer, solicitações, bloqueios, histórico, as versões das regras e as propostas. `politicas.yaml` é a primeira versão e a saída de emergência.
- `entrada`: na memória, a frequência por pessoa e IA, as recusas ainda não mandadas e o último limite recebido.
- `central` também: os gastos com o modelo, por chamada e por dia. `assistente`: na memória, uma conversa por pessoa.
- `painel`: só as sessões, na memória, cada uma com os dois crachás da pessoa. Keycloak: pessoas, senhas, equipes e identificadores das IAs.

## Crachá e prova
O crachá diz quem é a pessoa e a IA. O das IAs serve só em `/mcp`; o do painel, só em `/api/*`. Destino: o endereço de `/mcp` da `entrada` ou `central-mcp`.
O `assistente` tem identificador próprio no Keycloak (`assistente`), público, com PKCE e volta só para o painel. O painel faz um segundo login, sem tela, aproveitando a sessão aberta no Keycloak, e confere que veio a mesma pessoa. É esse crachá que ele manda ao `assistente`, e o `assistente` o repassa à `entrada`. O `assistente` confere assinatura, emissor, prazo e `azp`, mas quem decide continua sendo a `central`.
A prova diz que programa está chamando. JWT ES256 (ES384 na do `assistente`) de 30 segundos, no cabeçalho `X-Prova`, com `iss` (quem chama), `aud` (para quem) e `exp`. A chave nasce com o processo.
Quem recebe busca a chave em `/interno/chaves` do endereço configurado, guarda pelo `kid` e só busca de novo diante de um `kid` desconhecido, no máximo 2 vezes a cada 30 segundos: sem isso, provas inventadas viram um ataque à `central`. A `central` reiniciou, a chave mudou, e a chamada seguinte tem de funcionar.

## A ordem de uma chamada
1. `entrada`: tamanho, crachá, frequência. 2. `central`: prova, crachá, bloqueios, regras, dados. 3. Reembolso: pergunta o pedido à `sala-pedidos`, sem transação aberta.
4. **Transação 1:** trava a pessoa e o pedido (o número, porque a linha não está mais aqui), segura a trava de ação, lê os bloqueios, procura o id único, soma o que está em andamento, pago e aberto, decide e grava "permitido" com o pagamento "em andamento".
5. **Transação 2:** segura de novo a trava de ação, relê os bloqueios, chama a sala por até 1,5 segundo e grava o resultado. Bloqueou entre a 1 e a 2? Não chama: "falhou", e o valor sai da conta.
A trava de ação é a de hoje: as ações a dividem entre si, e quem bloqueia a pede só para si. Assim o bloqueio espera as duas transações em curso, e nenhuma solicitação ou pagamento nasce depois dele.
A transação 2 prende uma conexão durante a chamada: há um teto de chamadas por sala ao mesmo tempo, menor que o número de conexões. Acima dele, a chamada espera até 0,5 segundo **sem** prender conexão, e só então responde "tente de novo". É isso que impede uma sala lenta de parar o resto.
Ao repetir, o valor do pedido já conhecido é reaproveitado: esclarecer (1,5 s) e pagar (1,5 s) cabem nos 4,5 segundos da `entrada`.

## As regras, agora no banco
**Tabelas.** `versoes_das_regras`: só entra linha nova, e vale a de maior número. `propostas_de_regras`: um índice único parcial garante uma só `aguardando`, e o usuário da `central` só pode mudar a situação, quem resolveu, quando e o motivo da resposta.
**Ler.** O objeto `Regras` é imutável e fica guardado na memória pelo número da versão. Cada chamada pergunta ao banco qual é o número atual, na mesma consulta que já lê os bloqueios, e só carrega o conteúdo se o número for novo. O número atual nunca fica guardado entre chamadas: com duas `central` no ar, as duas mudam juntas.
**Usar.** Cada transação que decide pega as regras uma vez, depois da trava de ação, e usa o mesmo objeto até o fim dela, inclusive na linha do histórico. O mais simples é guardá-lo na própria transação: a primeira leitura **depois** da trava vale até o fim, e uma leitura antes da trava é erro. Quem hoje recebe `Regras` no construtor passa a pedir as que valem. Permitido, negado, aguardando e aprovado guardam a versão que decidiu; as outras linhas, a que valia quando foram escritas. Antes de perguntar à sala há uma conferência, em outra transação, só para não perguntar à toa: a decisão é a da transação 1, com uma leitura nova. Reservar tokens, consultar e ver solicitação seguem o mesmo caminho: trava, bloqueios, regras. A transação 2 relê os bloqueios, e não as regras: o que foi decidido termina como foi decidido.
**Aprovar.** Uma transação só: a trava de ação **só para si**, como quem bloqueia; a proposta travada; quem é, bloqueios, equipe (pelas regras de agora, e não pelas propostas), partida igual à atual e conteúdo válido; a versão nova, a proposta aprovada e a linha do histórico. Como as ações dividem essa trava, a mudança espera as que estão no meio, e nenhuma decide com a regra velha depois.
**Ao iniciar.** Lê e confere o arquivo; inválido, não inicia. Com uma trava do banco, compara o conteúdo com o da última versão que veio do arquivo. Diferente, nenhuma ainda, ou `REGRAS_DO_ARQUIVO=sim` com um conteúdo diferente do que vale: grava uma versão nova, cancela a proposta aberta e escreve no histórico, tudo junto. Igual: vale a última do banco. Se a última do banco não servir mais para este programa, vale o arquivo, do mesmo jeito.
**Resumo da versão.** O começo do SHA-256 do conteúdo arrumado sempre igual: campos em ordem, listas em ordem, dinheiro com duas casas. O mesmo conteúdo dá o mesmo resumo, venha do arquivo ou da tela. As linhas antigas do histórico ficam como estão.
**O que muda.** A `central` compara os dois conteúdos campo a campo e guarda `{"campo", "de", "para", "sentido"}`. Número que sobe, IA, ação ou tela que entra: "libera mais". O contrário: "restringe". Trocar quem aprova, ou criar e apagar equipe sem ação: "muda". O painel só dá nome em português aos campos.
**Conferir.** O arquivo e a proposta passam pelo mesmo código. O tamanho e o expoente dos números são conferidos antes de qualquer conta. Toda equipe citada em `telas`, `aprovadores` e `aprovadores_das_regras` precisa estar em `equipes`, mesmo sem ação (`direcao: {}`).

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
| `assistente` parado | A tela dele diz "assistente fora do ar". As outras telas e as outras IAs continuam |
| Gemini parado ou ocupado | O assistente diz que o modelo não respondeu, e mostra o que já foi feito |

## Uma mensagem ao assistente
1. O painel manda o texto e um id. O `assistente` acha a conversa pela pessoa do crachá, nunca por um id de conversa. Id repetido devolve a mesma resposta. O id do reembolso sai do id da mensagem, do pedido e do valor; se há um igual ainda sem resposta na conversa, é o dele que vale.
2. Pega em `/mcp` a lista de ferramentas da pessoa e a passa ao modelo **sem** o campo do id único, que ele mesmo preenche ao chamar.
3. Repete, até 6 vezes: `POST /modelo`; se veio pedido de ferramenta, chama `/mcp` e devolve o resultado ao modelo; se veio texto, acabou.
4. O que foi feito é montado com as respostas de `/mcp`, e não com o texto. Fica guardado na hora, para aparecer mesmo se o passo seguinte falhar.
O `assistente` conhece `/mcp` só pelo protocolo: ferramenta nova na `central` aparece nele sem mudar código.

## Uma pergunta ao modelo, na `entrada`
1. Confere prova, crachá, `azp` igual a `assistente`, tamanho e frequência (a mesma conta de `/mcp`). Só passam as instruções, a conversa e as ferramentas.
2. Reserva na `central`: bytes do pedido + 1.000 + máximo da resposta (2.048). Como o pedido tem no máximo 16 KB, uma reserva nunca passa de uns 19.500 tokens. O máximo da resposta já inclui o raciocínio do modelo.
3. Pergunta, por até 20 segundos, com no máximo 20 perguntas ao mesmo tempo. 4. Acerta com o uso que veio na resposta.
| O que houve | Acerto | Resposta ao `assistente` |
|---|---|---|
| Resposta com uso | o uso real, mesmo se passar da reserva | 200 |
| Recusa com 4xx, ou 429 do Gemini | zero | 503 `modelo_ocupado`, ou 502 se o pedido estava errado |
| Tempo esgotado, 5xx ou conexão caída | nenhum: a reserva fica | 503 `modelo_sem_resposta` |
| A `central` não aceitou o acerto | manda de novo a cada 10 segundos, guardado na memória | não muda |
Os 429 dizem o tipo: `teto_do_dia`, com a hora em que volta, ou `frequencia`.

**Na `central`**, a reserva é uma transação: trava a linha da pessoa no dia, lê os bloqueios, confere a equipe e soma só se couber. A soma do dia é uma linha por pessoa e dia, e a tela de gastos lê só ela. Acertar troca, na mesma transação, a reserva pelo total nas duas tabelas, e diminui a conta das que estão sem acerto. O total é o `total_tokens` do Gemini, que inclui o raciocínio e as ferramentas: é ele que conta no teto. O usuário do banco da `central` pode mudar as tabelas de gasto, e continua sem poder mudar o histórico.

**A API do Gemini** (Interactions, lida na documentação em 2026-12-31; daqui não se alcança o Google para conferir):
- `POST https://generativelanguage.googleapis.com/v1beta/interactions`, com o cabeçalho `x-goog-api-key` e `Api-Revision: 2026-05-20`. Corpo: `model`, `store: false`, `system_instruction` (texto), `input` (lista de passos), `tools`, `generation_config: {max_output_tokens, thinking_level: "minimal"}`.
- Passos: `{"type":"user_input","content":[{"type":"text","text":"..."}]}`, `model_output` com o mesmo `content`, `{"type":"function_call","id","name","arguments":{}}`, `{"type":"function_result","name","call_id","result":[{"type":"text","text":"..."}]}` e `thought`, com `signature`, que volta **sem mudar nada**.
- Ferramenta: `{"type":"function","name","description","parameters":{esquema JSON}}`.
- Resposta: `status` (`completed`, `requires_action` quando pede ferramenta, `incomplete` quando bateu no máximo), `steps` e `usage` (`total_input_tokens`, `total_output_tokens`, `total_thought_tokens`, `total_tool_use_tokens`, `total_tokens`).
A chave chega em `GEMINI_API_KEY` (ou no caminho em `GEMINI_API_KEY_ARQUIVO`) e o nome do modelo em `GEMINI_MODELO`. Só essa ligação respeita o `HTTPS_PROXY` do computador; as de dentro do projeto, nunca.
O modelo de demonstração recebe e devolve este mesmo formato: o `assistente` não sabe com qual dos dois fala, só que `demonstracao` veio verdadeiro ou falso.

## Avaliador
Mora em `assistente/testes/evals_assistente.py`, no formato de `memoria/evals.md`, e quem o roda com o Gemini é `esteira evals`, que sobe o projeto com a chave. O que só vale na medição, como o arquivo de regras com o teto de tokens e o limite diário altos, fica em `provas/medicao.env` (`POLITICAS=...`). O mesmo código roda nos testes comuns com um modelo de mentira, inclusive um que obedece a ordens escondidas, para provar que ele reprova.
Ele conversa pela rota do `assistente`, com login de verdade, e confere pelo histórico, com o crachá da Carla.

## Docker Compose
O `assistente` fica em duas redes `internal`: uma só com o `painel`, outra só com a `entrada` e o Keycloak. A `entrada` precisa sair para a internet, para alcançar o Gemini. A chave chega a ela por arquivo; sem ele, vale o modelo de demonstração.
Um PostgreSQL, com três bancos, três usuários e `max_connections` acima da soma das conexões dos três programas. Redes: uma só para `central` e `sala-pedidos`, outra só para `central` e `sala-reembolsos`, e uma de cada programa com o banco. As das salas são `internal`. As senhas nascem num passo que roda uma vez e chegam por arquivo, num volume de cada programa.
O navegador e os programas veem o Keycloak por endereços diferentes: o emissor continua `http://localhost:8180`, e os programas buscam chaves e tokens pelo endereço de dentro.
As imagens de base são as listadas em `docs/imagens.txt`, fixadas pelo resumo (`@sha256`). A máquina onde se constrói já as tem, e não baixa outras.

## O que não fazer
- Chamar a sala antes de gravar a decisão, ou dentro da transação que decide.
- Tratar demora como "não pago", ou mandar pagar de novo com outro id sem encerrar o primeiro.
- Chamar o modelo antes de reservar, ou devolver a reserva quando não se sabe se ele gastou.
- Mostrar como feito o que só o texto do modelo diz que foi feito. Deixar o modelo criar o id único.
- Guardar bloqueios ou somas na memória. Decidir permissão no `painel`, na `entrada` ou numa sala.
- Guardar as regras num objeto que nasce com o programa, ou ler as regras duas vezes na mesma decisão.
- Aceitar do painel a lista do que muda, ou qualquer mudança nos três campos que só mudam pelo arquivo: eles vêm na proposta, iguais aos atuais.
- Senha fixa entre programas, mesmo "de teste".
