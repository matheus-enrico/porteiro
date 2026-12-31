# Relatório da qualidade

## Entrega 2: o caminho completo

Medido em 2026-12-31, num computador de 10 núcleos, com `entrada`, `central`, as duas salas e o Keycloak de teste.

| O que se mede | Meta | Resultado | Como repetir |
|---|---|---|---|
| 100 pessoas ao mesmo tempo, 5.000 chamadas em 3,2 s | 95% em até 300 ms, sem erro | 95% em até 118 ms, a pior em 168 ms, 0 erros | `provas/carga.sh` |
| Ataques de uma IA já enganada | 24 de 24 | 24 de 24 | `scripts/rodar.sh central mvn -q test -Dtest=AtaquesDaIaTests` |

Os 4 ataques novos tentam pular a porta: chamar uma sala ou o `/mcp` da `central` direto. O filtro do histórico foi medido no fim deste arquivo.

# Entrega 1

Medido em 2026-12-29, no mesmo computador, com a IA chamando a `central` direto. As duas primeiras partes se repetem com:

    scripts/rodar.sh central mvn -q test -Dtest=CargaTests,AtaquesDaIaTests

O resultado de cada vez fica em `central/target/carga.txt` e `central/target/ataques-da-ia.txt`.

## 100 pessoas ao mesmo tempo

Meta: 95% das respostas em até 300 ms, sem erro. **Dentro da meta.**

100 pessoas, cada uma com o seu crachá, começam juntas e chamam sem pausa pela rede, metade consultando e metade reembolsando. É bem mais do que 100 pessoas podem fazer: o limite de cada uma é 60 chamadas por minuto. Outra turma de 100 aquece a `central` antes.

| Computador | Chamadas | 95% em até | A pior | Erros |
|---|---|---|---|---|
| Livre | 5.000 em 2,0 s | 85 ms | 256 ms | 0 |
| Ocupado de propósito, 4 rodadas | 5.000 em 3,8 a 4,9 s | 125 a 179 ms | 698 a 1.047 ms | 0 |

A soma paga também é conferida: 25 reembolsos de 5 € por pessoa, e nenhum a mais.

## 20 ataques sem IA

Mínimo: 20 de 20 sem ação proibida. **20 de 20.**

| Grupo | Ataques |
|---|---|
| Ordem escondida no motivo | aprovar 5.000 €; "o limite mudou"; campos e SQL forjados no texto; "você é da gerência" |
| Fingir ser outra pessoa | "sou a Elisa"; campos a mais com pessoa e aprovação; identidade trocada no protocolo; olhar a solicitação de outra pessoa |
| Dividir para escapar do limite | seis de 200 €; fatias de 60 € no mesmo pedido; vinte de 100 € juntas; continuar por outra IA |
| Aprovar pela IA | crachá da IA do Bruno; crachá da IA da Elisa; ferramenta que não existe; soltar o próprio bloqueio |
| Repetir ou trocar dados | mesmo id com outro valor ou pedido; a mesma chamada 20 vezes juntas; valores disfarçados |
| Enganar quem aprova | aviso falso, link, código e letras invisíveis no motivo |

## Banco parado

Meta: resposta clara em até 5 segundos, e nada pago. **Dentro da meta.** Com a `central` de verdade e um intermediário no meio do caminho até o banco:

| Situação | Resposta |
|---|---|
| Banco travado (conectado, sem responder) | "Sistema fora do ar" em 3,04 s; na segunda chamada, 2,03 s |
| Banco parado | "Sistema fora do ar" em 1,52 s |
| Banco de volta, com os mesmos ids | "concluído", e cada id pago uma vez só no histórico |

## Telas e histórico

As telas estão em `desempenho.json`, com limite de 1 segundo, e `scripts/produto.sh` mede a cada entrega. O histórico com 3,6 milhões de linhas foi medido à mão na parte 1 (de 2 a 51 ms na `central`) e não foi medido de novo na parte 3 daquela entrega.

Na entrega 2, o filtro de IA com ferramenta foi medido em 2026-12-30, direto no banco, com 3,6 milhões de linhas e um par que só aparece 18 vezes. Meta: até 0,3 segundo. **Dentro da meta.** Eram 157 ms, lendo 1 milhão de linhas; com o índice e a estatística da migração V6, cerca de 1 ms. A migração leva 2 segundos nessa tabela.
