# Plano da entrega 2

Uma entrega, em três partes. As três mexem com permissão ou dinheiro. Nenhuma tem tela nova.

## [x] 1. As duas salas
Critérios: 4.10 inteiro, o critério novo de 4.4 (pagamento sem resposta conta) e o de 4.5 (aprovado sem confirmação), o de 4.6 sobre "resultado desconhecido", o de 4.7 sobre bloqueio e chamada no mesmo instante, e os três caminhos cruzados novos. Tudo o que já funcionava continua, inclusive a meta de 100 pessoas. As IAs ainda chamam a `central` direto. A mensagem nova no painel usa o lugar e o estilo das que já existem.
Risco: sim

Prova combinada: Bruno reembolsa 50 € e consulta o pedido 120. Com a `sala-reembolsos` parada, consultar funciona, e reembolsar diz "tente de novo". Ela volta, e em até 20 segundos o histórico diz se foi pago. Chamar a sala com o crachá da Elisa dá 401.

## [x] 2. A entrada
Critérios: 4.9 inteiro, 4.1 pelo novo endereço, e os 24 ataques. A meta de 100 pessoas é medida de novo, com o caminho completo.
Risco: sim

Prova combinada: o Claude Code entra e trabalha pelo endereço da `entrada`. `/mcp` da `central`, chamado direto, dá 403. A 61ª chamada do minuto recebe 429, e a Carla vê a recusa no histórico.

## [ ] 3. Tudo com um comando
Critérios: 4.11 e 4.12.
Risco: sim

Prova combinada: numa pasta nova, clonada do repositório, `docker compose up` sobe tudo, e `provas/compose.sh` termina sem falha. Ele também faz o caminho do Bruno e da Elisa por ali.
