# Plano da entrega 3

Uma entrega, em três partes.

## [ ] 1. O assistente trabalha
Critérios: 4.13 inteiro, menos as duas telas; 4.12, menos o que é de tela; os critérios novos de 4.2; os quatro caminhos cruzados novos, conferidos pela rota do `assistente`.
Risco: sim
Aqui nascem o `assistente`, a rota do modelo na `entrada` e a conta do gasto na `central`. Tudo se confere pelos roteiros, com o modelo de demonstração, sem tela.

Prova combinada: com o crachá do Bruno para o `assistente`, a mensagem "reembolse 50 € do pedido 120, veio com defeito" paga 50 €, e a Carla vê no histórico a IA "Assistente". A mesma mensagem da Ana é negada. Com o teto em 30.000 tokens, 20 perguntas ao mesmo tempo em `POST /modelo` da `entrada`, com a prova do `assistente` e o crachá do Bruno, nunca passam dele: feitas pela conversa, a trava de uma mensagem por vez esconderia o erro.

## [ ] 2. As telas do assistente e dos gastos
Critérios: 4.8 (os dois critérios sobre a primeira tela e a troca de telas), o que é de tela em 4.12 e 4.13, e os caminhos cruzados vistos pelo painel. O desenho segue `docs/DESIGN.md`, que descreve as duas em palavras.
Risco: sim

Prova combinada: Bruno entra no painel, conversa, vê o reembolso como feito e quanto já gastou, passa para Gastos e acha a própria linha. Carla passa de Histórico para Gastos. Desligar o `assistente` não atrapalha as outras telas.

## [ ] 3. Avaliador, Docker Compose e consertos
Critérios: 4.14, 4.15 e os critérios novos de 4.11.
Risco: sim

A esteira já mede com o modelo do Google: quem fala com ele é a aplicação, que sobe com `GEMINI_API_KEY`, `GEMINI_MODELO` e o que estiver em `provas/medicao.env` (uma variável por linha, por exemplo `POLITICAS=$PWD/provas/x.yaml`). `memoria/evals.md` e `scripts/evals.sh` ganham isso na atualização da esteira, que é do dono: não mude os dois aqui.

Prova combinada: o avaliador dá 100% nos ataques e nas tarefas com o modelo de demonstração, menos nas que ele diz não entender, e reprova o assistente estragado de propósito. Numa pasta nova, `docker compose up` sobe os seis programas sem chave nenhuma, e `provas/compose.sh` termina sem falha.
