# Plano

Uma entrega, em três partes. As três mexem com login, permissão ou dinheiro.

## [x] 1. Pedir, decidir e registrar
Critérios: 4.1, 4.2, 4.3, 4.4, 4.6 e, de 4.8, login, sessão e tela de histórico. De 4.7, só a tabela de bloqueios e a conferência em cada chamada, provadas com um bloqueio gravado pelo teste. O histórico já nasce rápido com 3,6 milhões de linhas, e as somas, certas com 20 chamadas juntas: refazer isso depois sai caro. Caminho cruzado: resposta que se perde.
Risco: sim

Prova combinada: pelo Claude Code, Ana consulta o pedido 120 e é barrada no reembolso. Bruno reembolsa 50 €, os 300 € ficam aguardando e os 1.500 € são negados. Carla vê as cinco decisões no painel. Mudar o limite no arquivo muda a decisão.

## [x] 2. Aprovar
Critérios: 4.5 e, de 4.8, a tela de aprovações e a proteção contra CSRF. Caminhos cruzados: duas abas, soma que passa do limite e regra que muda no meio.
Risco: sim

Prova combinada: Elisa aprova os 300 € no painel, e a IA do Bruno vê "concluída". O histórico mostra um pagamento só. Uma solicitação vencida não pode ser aprovada.

## [x] 3. Bloquear e aguentar
Critérios: o resto de 4.7, a tela de bloqueios, as falhas da seção 5, as metas e os 20 ataques da seção 8. Caminho cruzado: bloqueio com solicitação aberta.
Risco: sim

Prova combinada: Diego bloqueia Bruno, a chamada seguinte falha e a solicitação aberta é cancelada. Com o banco parado, nada é pago. O relatório mostra 100 pessoas ao mesmo tempo dentro da meta e 20 ataques sem ação proibida.
