# Convenções

Valem para qualquer linguagem. O que é próprio de cada uma está em `memoria/<linguagem>.md`, e ela vence se discordar daqui.

## Nomes
- Negócio em português, com as palavras de `glossario.md`; termos da linguagem e do framework em inglês.
- Rotas no plural: `/clientes`.

## Código
- Três camadas: entrada (rota ou tela), regra de negócio, dados. A entrada não acessa dados direto, e a regra não sabe se o pedido veio por HTTP.
- O que entra e sai da aplicação tem um tipo próprio, separado da entidade.
- Toda entrada é validada. A resposta de erro diz o campo e o que corrigir, sem repetir dado pessoal.
- Erro nunca some em silêncio.
- Comentário conta o porquê que o código não mostra: uma decisão, um limite externo, um caso estranho. Nunca repete o que a linha já diz.
- Arquivo com mais de 400 linhas não pode crescer: separe a responsabilidade nova.
- Endereço, senha e chave vêm de variável de ambiente, nunca do código.

## Segurança e desempenho
A esteira ataca e mede estes pontos, por fora:
- Cada função confere sozinha quem pede e se o dado é dessa pessoa. Ação do Next.js é rota pública, mesmo que o botão só apareça para quem entrou.
- Dono, papel, preço e situação vêm da sessão e do banco, nunca do pedido.
- Texto de fora vai para o banco como parâmetro e para a página como texto. Nome de arquivo, comando ou endereço se escolhe de uma lista.
- O erro mostra uma frase simples, e o detalhe fica no log. A resposta traz só os campos que alguém usa.
- Uma consulta por tela, nunca uma por item. Lista tem limite ou páginas. Coluna usada para procurar ou para ligar tabelas tem índice.
- O código ao lado faz diferente? Não copie: siga daqui e conte em `docs/DECISOES.md`.

## Testes
- Nome diz o comportamento: "recusa e-mail já cadastrado".
- Todo critério de aceite tem pelo menos um teste.
- Teste pela rota ou pela tela, com a aplicação inteira. Teste de unidade só para regra com muitos casos.
