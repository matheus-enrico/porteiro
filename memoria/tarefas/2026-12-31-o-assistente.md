# O assistente, o modelo e os gastos

- Os tempos dependem uns dos outros: o modelo tem 20 s na `entrada` (`esperaDoModelo`) e 28 s no `assistente` (`ESPERA_DO_MODELO`). A repetição do reembolso espera 5,5 s porque antes de 5 a `central` ainda não pergunta à sala.
- Um "negado" na repetição de um reembolso não diz que o primeiro não saiu. Não apague o id guardado por causa dele (`servicos/acoes.py`). E a mensagem que o esclarece fica com ele em `_herdados`: apagado ali, o segundo pedido do modelo pagaria outra vez.
- Toda `function_call` guardada na conversa precisa do seu `function_result`, até a que não foi feita. Sem ele, o Gemini recusa a conversa dali em diante.
- `/modelo` recusa campo e tipo de passo que não conhece. Campo novo no `assistente` entra antes em `negocio/pergunta.go`.
- Cada mensagem gasta de 1 a 6 das 60 chamadas por minuto da pessoa com o `assistente`, e consulta também conta. Ler e limpar a conversa gastam 1 cada, porque conferem na hora se a pessoa ainda pode. Roteiro que conversa muito usa uma pessoa só dele. A `vera` é de `assistente-teto.sh`, que gasta o dia dela: em outro roteiro ela passa sozinha e falha na rodada inteira.
- `kill` no `assistente` e um servidor de chaves no lugar dele é o jeito de chamar `/modelo` direto: veja `provas/assistente.sh`.
- `scripts/ataques.py` repete a primeira consulta de cada rota que os roteiros fizeram. No GitHub não há navegador, e os roteiros de tela não contam: cada rota precisa de um roteiro sem ele.
- Ver também [[tarefas/2026-12-30-a-entrada]].
