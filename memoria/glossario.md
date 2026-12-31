# Glossário

As palavras do negócio, cada uma com um sentido só. Quem escreve é o SPEC, conversando com o dono.
Use estes nomes no código, nos testes, no plano e no PR.

- **Pedido**: a compra na loja. Não usar para o que a IA pede.
- **Chamada**: cada vez que uma IA usa uma ferramenta do Porteiro.
- **Solicitação**: um reembolso que espera a aprovação de uma pessoa.
- **Crachá**: o token que diz quem é a pessoa e qual é a IA.
- **Regras**: o que a empresa permite. Começam em `politicas.yaml` e podem mudar pela tela. Não usar: políticas, configuração.
- **Proposta**: uma mudança das regras que espera a aprovação de outra pessoa. Não usar para reembolso, que é solicitação.
- **Retirar**: quem propôs desiste da própria proposta. Não usar: cancelar, que é quando o Porteiro a encerra.
- **Equipe**: o grupo da pessoa no Keycloak. Uma só por pessoa. Não usar: perfil, papel.
- **Bloqueio**: corta na hora uma pessoa, uma IA ou uma ferramenta. Não usar: revogação.
- **Sala**: programa que só executa uma ferramenta, a mando da `central`, e não decide nada.
- **Pagamento**: a ordem que a `central` manda à `sala-reembolsos`, com id próprio. Não usar para a compra.
- **Encerrar**: fechar um pagamento sem resposta. A sala diz que já pagou, ou nunca mais paga aquele id.
- **Prova**: o token curto com que um programa mostra a outro quem é. Não usar: crachá, que é da pessoa.
- **Assistente**: o agente de IA que vem com o projeto. Para o Porteiro, é uma IA como as outras. Não usar: agente, robô, bot.
- **Modelo**: o Gemini, ou o modelo de demonstração, que responde quando não há chave.
- **Tokens**: a medida do que se gasta com o modelo. Sempre no plural. Não usar para o crachá nem para a prova.
- **Reserva**: os tokens separados na `central` antes de chamar o modelo.
- **Acertar**: trocar a reserva pelo gasto real. Não usar: liquidar, confirmar.
- **Teto**: o máximo de tokens por pessoa por dia. Para dinheiro, a palavra é limite.
- **Avaliador**: o programa que mede o assistente com 40 casos.
