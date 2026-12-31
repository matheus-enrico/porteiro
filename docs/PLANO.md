# Plano da entrega 7

Uma entrega, em duas partes. O número segue a lista de `docs/PROXIMAS.md`: é a quarta a ser construída.

## [x] 1. As regras mudam com duas pessoas
Critérios: 4.16 inteiro, menos o que é de tela; os critérios novos de 4.2, 4.5, 4.6, 4.7 e 4.13; os 27 ataques; os caminhos cruzados novos, conferidos pelas rotas da `central`.
Risco: sim
Aqui as regras passam a morar no banco, e a `central` ganha as rotas de propor, aprovar, negar e retirar. Tudo se confere pelos roteiros, sem tela.

Prova combinada: com o crachá do painel, Bruno propõe subir o limite direto para 300 €, e a Elisa aprova. Na mesma hora, sem reiniciar, um reembolso de 250 € do Bruno pela `entrada` é pago direto. Enquanto 20 reembolsos de 250 € correm ao mesmo tempo, o limite volta para 200 €: nenhum que comece depois do "valendo" é pago direto. Reiniciar a `central` mantém o limite; mudar o arquivo e reiniciar troca as regras e aparece no histórico. Depois de um estrago pela tela, `REGRAS_DO_ARQUIVO=sim` com o arquivo original traz as regras de volta.

## [ ] 2. A tela de regras
Critérios: o que é de tela em 4.16 e nos caminhos cruzados, com o que o `assistente` faz quando as regras mudam no meio; o critério de 4.8 sobre a troca de telas; os quatro eventos novos no filtro e no detalhe do Histórico; o README, com a tela e a saída de emergência; `provas/compose.sh` conferindo que uma regra mudada na tela continua valendo depois de parar e subir. O desenho segue `docs/DESIGN.md`, que descreve a tela em palavras.
Risco: sim

Prova combinada: Bruno propõe na tela, vê que espera outra pessoa e não tem botão para aprovar. Elisa vê as duas mudanças com "libera mais" e "restringe", aprova pelo celular, e a tela diz "valendo". Bruno volta e vê o limite novo. Carla acha a mudança no histórico, com quem propôs e quem aprovou.
