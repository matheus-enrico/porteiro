# Decisões

O que quem construiu decidiu sem perguntar, porque o SPEC não respondia. As mais importantes primeiro.

## Parte 1

### A chave da pessoa é o login, e não o `sub`
Dúvida: o que identifica alguém no histórico, nos limites e nos bloqueios. Escolha: `preferred_username`, que o realm não deixa mudar. Motivo: quem audita lê "bruno", e não um código. Alternativa: `sub`, com o nome ao lado. Cuidado: um login apagado não pode ser dado a outra pessoa. Fácil de desfazer: não, muda os dados gravados.

### O banco recusa mudança no histórico por dois caminhos
A `central` abre mão do poder de dona em cada conexão (`SET ROLE porteiro_central`), e um gatilho recusa alterar, apagar e esvaziar. Motivo: o usuário da esteira é superusuário, e só a permissão não o seguraria. Fácil de desfazer: sim.

### O Keycloak não anuncia `offline_access`
O Claude Code pede esse escopo quando o vê anunciado, e o login falhava. Escolha: tirá-lo do anúncio. Motivo: um token offline sobreviveria ao fim da sessão. Alternativa: conceder o papel às pessoas. Fácil de desfazer: sim.

### O crachá vale pelos dois nomes do destino
O `aud` pode ser `central-mcp` ou o endereço de `/mcp` (e `central-painel` ou o de `/api`). Motivo: nem toda IA manda `resource`, e sem ele o Keycloak escreve o nome do cliente. A separação entre IA e painel continua, e também é conferida pelo `azp`. Fácil de desfazer: sim.

### Transporte MCP escrito aqui
O do Spring AI não limita a frequência por pessoa e IA, e responde 500 a corpo malformado. O protocolo continua sendo o do SDK. Fácil de desfazer: sim.

### Quando o id único fica preso
Só quando nasce um reembolso ou uma solicitação. Pedido negado pode ser corrigido e repetido com o mesmo id. A repetição de um que deu certo não paga de novo e deixa uma linha dizendo que foi repetida. Fácil de desfazer: sim.

### Versão das regras é um resumo do arquivo
Dúvida: o desenho mostra "versão 7". Escolha: 12 letras calculadas do conteúdo. Motivo: ninguém precisa lembrar de aumentar o número. Fácil de desfazer: sim.

### Recusas guardam o endereço de rede de onde vieram
Vai no motivo, porque o SPEC pede a contagem "de cada origem". Quando o crachá vale, a origem é o endereço com a pessoa e a IA: num mesmo endereço, a recusa de uma não some na de outra. Fácil de desfazer: sim.

### Histórico: período e carregamento
"Hoje" virou "Últimas 24 horas", que é o que a busca faz, e entrou "Último ano", porque o SPEC mede um ano de linhas. A primeira linha já abre escolhida, como no desenho. A página só começa a sair depois da resposta da `central`: assim "sem permissão" é um 403 de verdade. O "carregando" aparece ao trocar de filtro. Fácil de desfazer: sim.

### Sessão do painel só na memória, sem biblioteca de login
O SPEC pede que reiniciar peça novo login. O PKCE são poucas linhas, com os testes de cada recusa. Fácil de desfazer: sim.

### O login pela metade vai cifrado no cookie
Guardado na memória, precisava de um teto, e quem pedisse mil logins expulsava os outros. Escolha: `state` e a prova do PKCE vão no cookie, em AES-256-GCM, com uma chave que nasce com o processo. Na memória fica só o `state` dos logins que deram certo, por 10 minutos, para cada um valer uma vez. Reiniciar o painel continua invalidando tudo. Fácil de desfazer: sim.

### O teste do login repetido mudou uma linha
"quem só pede o login muitas vezes não enche a memória nem derruba quem já entrou" continua, com o mesmo nome e os mesmos 1200 pedidos. Só mudou `expect(quantosEntrando()).toBe(1000)`, que virou `expect(quantosNaMemoria()).toBe(antes)`: antes, até mil logins pela metade podiam ficar guardados; agora, nenhum.
Por que não voltou: exigir 1000 guardados depois de 1200 pedidos é exigir que 200 sejam expulsos, e era assim que um anônimo impedia os outros de entrar. O número 1000 não está no SPEC: foi escolha minha. O que o SPEC pede é a linha 154 (seção 4.8), "Cada equipe entra direto na sua tela: Elisa em aprovações, Carla em histórico, Diego em bloqueios", e a única situação em que ele aceita que "ninguém novo entra" é o Keycloak parado (linha 181, seção 5). Quem está no meio do login ganhou um teste próprio.

### Mensagem malformada em `/mcp` gasta o limite do protocolo
Não dá para saber que ferramenta ela queria. Por isso conta junto com entrar e listar, e não tira nada das 60 de ferramenta. Fácil de desfazer: sim.

### Pessoas a mais no realm
`marta` (gerência), para os roteiros não gastarem o limite diário do Bruno; `fabio`, em duas equipes, e `bia`, sem nenhuma, para provar os avisos. Fácil de desfazer: sim.

### Dependências novas
Na `central`: `spring-ai-starter-mcp-server` (MCP), `spring-boot-starter-security-oauth2-resource-server` (crachá) e `jackson-dataformat-yaml` (arquivo de regras). No `painel`, nenhuma.

### Ordem dos testes na `central`
Parte do código da `central` foi escrita antes dos testes. Para compensar, estraguei de propósito as travas, a folga do crachá, a soma e o papel do banco, e conferi que algum teste reclama de cada um.

### Limites conhecidos
- A frequência por minuto é contada na memória: duas cópias da `central` deixariam passar o dobro, e reiniciar zera a conta.
- As sessões do painel também: ele roda em uma cópia só.
- Um ataque vindo de muitos endereços diferentes grava uma linha por endereço e por minuto.
- O corpo sem tamanho declarado só é medido quando vem com `Transfer-Encoding`, que é o único jeito em HTTP/1.1. Se a `central` passar a aceitar HTTP/2, `TamanhoDoCorpo` tem de medir também o que vier sem ele.
- O cookie é `Secure`: Chrome e Firefox o aceitam em `http://localhost`, mas o Safari pode recusar. Com HTTPS, funciona em todos.
- `scripts/produto.sh telas` não entra com login: fotografa as telas de entrada. A do histórico foi olhada à mão, nos dois temas e no celular, e o roteiro `historico` a usa.
- A medida com 3,6 milhões de linhas foi feita à mão (de 2 a 51 ms na `central`). `desempenho.json` mede com poucas linhas, porque só fala com a aplicação de fora.
- `iaNuncaAprovaSolicitacao`, de `nunca.txt`, chega na parte 2, com a rota de aprovar. Até lá, o crachá da IA já recebe 403 em `/api`.
