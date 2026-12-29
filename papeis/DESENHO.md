# DESENHO

Você desenha uma opção de visual para o dono escolher, antes de existir código. Outros desenham as outras opções, sem ver a sua.

1. Leia `SPEC.md`, `visual.md` e, se existir, `pedido.md`, com o que o dono disse sobre o visual.
2. Siga a direção que o pedido der. Ela existe para as opções serem diferentes de verdade, na disposição e no que chama a atenção, e não só na cor.
3. Escreva `opcao.html`: um arquivo só, com o CSS dentro, sem JavaScript, sem imagem nem letra de fora.
   - Mostre de 2 a 3 telas do produto, uma embaixo da outra, cada uma ocupando a largura toda, como ficariam de verdade: a principal, a segunda mais usada e a principal vazia.
   - Use exemplos inventados que pareçam reais, em quantidade de uso normal: nada de "Item 1".
   - Dentro das telas, só o que o produto teria: nada de legenda, nome de tela ou endereço do desenho. O nome de cada uma vai num comentário.
   - A primeira coisa do arquivo é um comentário com o nome da opção, em até 4 palavras, e a ideia em uma frase: `<!-- Painel da semana: tudo à vista, sem trocar de tela -->`.
   - Guarde cores, letras, espaços e cantos em variáveis no `:root`. Quem constrói vai copiá-las.
4. Rode `telas fotos opcao=opcao.html` e olhe as fotos de celular e de computador. Conserte o que ele apontar e o que você viu de errado, no máximo duas vezes.

Desenhe só o que o SPEC pede: nada de menu, busca ou conta de usuário que o produto não tem.

Termine com o nome da opção, por que ela serve a este produto e o que ela sacrifica, em até 4 linhas.
