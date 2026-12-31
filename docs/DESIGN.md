# DESIGN

Visual: escolhido em 2026-12-29, opção A com os bloqueios da B

O desenho é `docs/visual.html`. As medidas abaixo saíram dele. O que ainda não está desenhado lá vem marcado com "só em palavras".

## Em uma frase
Uma portaria calma, em cinza quente e grafite, sem branco: a primeira coisa que se vê é o bloco em destaque, com o que pede atenção agora, e nele o valor bem grande e o tempo que resta. O que só este produto tem é o relógio: a linha em cima de cada solicitação encolhe até ela vencer.

## Medidas

**Cores.** O tema segue o computador (`prefers-color-scheme`).

| Papel | Nome no CSS | Claro | Escuro |
|---|---|---|---|
| Fundo | `--fundo` | `#d3d0cb` (luminosidade 81%) | `#1f1e1d` (12%) |
| Cartão: tabela e filtros | `--folha` | `#e0ddd9` (86%) | `#292826` (15%) |
| Texto | `--texto` | `#2b2a28` | `#d9d6d1` (84%) |
| Texto suave | `--apoio` | `#4f4d49` | `#a8a49e` |
| Linha que só separa | `--linha` | `#b6b2ac` | `#42403d` |
| Borda de botão e campo, e o relógio | `--relogio` | `#6b6862` | `#8c8882` |
| Certo, e o botão Aprovar | `--sim` | `#2f5d4a` | `#8fb5a1` |
| Texto sobre o botão Aprovar | `--sim-texto` | `#e0ddd9` | `#1f2b25` |
| Errado | `--nao` | `#853a35` | `#d99f97` |
| Espera, e o foco do teclado | `--espera` | `#6b4817` | `#d3ac76` |

**Bloco em destaque** (classe `escuro`): grafite suave no claro, e um pouco mais claro que o fundo no escuro. Dentro dele, estas cores tomam o lugar das de cima.

| Papel | Nome no CSS | Claro | Escuro |
|---|---|---|---|
| Fundo do bloco | `--painel` | `#3a3937` (22%) | `#353331` (20%) |
| Texto | `--painel-texto` | `#dedbd6` | `#d9d6d1` |
| Texto suave, bordas de botão e campo | `--painel-apoio` | `#b8b4ae` | `#aeaaa4` |
| Linha | `--painel-linha` | `#5c5a56` | `#54514d` |
| Certo, e o botão Aprovar | `--painel-sim` | `#93b8a5` | `#8fb5a1` |
| Texto sobre o botão Aprovar | `--painel-sim-texto` | `#1f2b25` | `#1f2b25` |
| Errado | `--painel-nao` | `#dba69f` | `#d99f97` |
| Botão Bloquear | `--painel-nao-fundo` | `#c58c84` | `#c58c84` |
| Texto sobre o botão Bloquear | `--painel-nao-texto` | `#2a1816` | `#2a1816` |
| Espera, foco e relógio | `--painel-espera` | `#d9b27c` | `#d3ac76` |

**Contraste.** O menor de um texto é 4,9 no claro (verde sobre o fundo) e 5,4 no escuro (texto suave no bloco). O menor de uma borda de botão ou campo é 3,6 no claro e 4,2 no escuro. O mínimo aceito é 4,5 no texto e 3 na borda. A exceção é a borda de um botão desligado, que usa `--linha`.

**Letra.** A do sistema: `-apple-system, BlinkMacSystemFont, "SF Pro Text", "Segoe UI", Roboto, "Helvetica Neue", Arial, sans-serif`. Números com largura fixa (`tabular-nums`).

| Uso | Computador | Celular | Peso |
|---|---|---|---|
| Valor em destaque, contagem de bloqueios | 80 px | 60 px | 650 |
| Título da tela vazia | 80 px | 46 px | 650 |
| Valor na fila e no detalhe | 38 px | 38 px | 650 |
| Título da tela | 30 px | 26 px | 650 |
| Destaque médio: prazo, pedido em destaque, nome do bloqueado | 19 px | 19 px | 600 a 650 |
| Botões principais: Aprovar e Negar do destaque, Bloquear | 17 px | 17 px | 600 |
| Texto comum e botões (altura de linha 1,45) | 15 px | 15 px, e 16 px nos campos de escrever | 400 e 600 |
| Tabela e detalhe | 14 px | 14 px | 400 e 620 |
| Ajuda, cabeçalho da tabela, aviso de texto não conferido | 13 px | 13 px | 400 e 500 |

**Espaços.** 4, 8, 12, 16, 24, 32 e 48 px. Margem da tela: 40 px no computador, 16 px no celular.

**Cantos.** Campo, filtro e texto da IA: 12 px. Bloco em destaque e tabela: 24 px, e 22 px no celular. Botão e escolha de tipo: totalmente redondos (999 px).

**Sombras.** Nenhuma. O que separa é a diferença de tom.

**Movimento.** Só a cor do botão, em 0,15 s, e nada para quem pede menos movimento.

## Peças

- **Cabeçalho**: 60 px de altura. À esquerda, a porta em traço de 1,8 (20 px) e "Porteiro"; à direita, nome e equipe em texto suave e o botão "Sair", de 44 px. Igual em todas as telas.
- **Troca de telas** (só em palavras): só para quem tem mais de uma. Os nomes ficam no cabeçalho, 32 px depois de "Porteiro", em 15 px; a tela atual em peso 600 e com uma linha de 2 px embaixo, as outras em texto suave. No celular, descem para uma segunda linha de 44 px.
- **Botão**: 48 px de altura (54 px no celular). No destaque e em "Bloquear", 60 px (54 px no celular). Aprovar é cheio, em verde; Bloquear é cheio, em vermelho apagado; os outros têm só a borda de 1,5 px. Com o mouse em cima, clareia 12%.
- **Aprovar e Negar**: separados por 48 px na fila e por 32 px no celular. No destaque do computador, um em cima do outro, com pelo menos 32 px entre eles.
- **Campo**: pelo menos 48 px de altura, borda de 1 px, nome em cima e ajuda embaixo. Com o mouse, a borda fica da cor do texto.
- **Campo com sugestões**: a pessoa, a IA ou a ferramenta é escrita. Depois da primeira letra abre, 6 px abaixo, uma lista com no máximo 5 nomes que combinam, em linhas de 44 px, com o nome à esquerda e a equipe à direita. Nunca carrega nem mostra a lista completa. O desenho tem nomes fixos de exemplo; na aplicação, a lista filtra, anda com as setas, escolhe com Enter e fecha com Esc.
- **Escolha de tipo** (Pessoa, IA, Ferramenta): três partes de 44 px numa cápsula com borda; a escolhida fica cheia. Trocar o tipo troca o campo de baixo.
- **Filtro**: 44 px de altura, fundo de cartão, borda de 1 px e uma seta de traço.
- **Relógio**: linha de 3 px na fila e de 6 px no destaque. A parte cheia é o tempo que resta sobre o prazo total. O tempo está sempre escrito junto.
- **Texto enviado pela IA**: borda tracejada de 1 px, com "Texto enviado pela IA, não conferido" em cima. Sempre texto puro, sem link, imagem ou código.
- **Situação**: sempre a palavra escrita; a cor só reforça.
- **Linha da tabela**: 38 px. Com o mouse, fica da cor do fundo. A escolhida fica da cor do bloco em destaque, com uma marca de 4 px à esquerda no computador.
- **Foco do teclado**: contorno de 3 px na cor de espera, afastado 2 px.
- **Desligado**: texto suave, borda na cor de linha, sem mudar com o mouse.
- **Carregando** (só em palavras): o botão mantém o tamanho, fica desligado e troca o texto por "Aprovando", "Negando" ou "Bloqueando".
- **Erro no campo** (só em palavras): borda na cor de errado e, no lugar da ajuda, a frase que diz o que falta, como "Escreva o motivo".
- **Aviso** (só em palavras): uma faixa com fundo de cartão, canto de 12 px, borda de 1 px e a frase inteira, logo abaixo do cabeçalho. Sem fundo colorido.

## Telas

**Aprovações (Elisa).**
- No computador: título com a quantidade e, à direita, a soma das que aguardam. A que vence primeiro fica no bloco em destaque, em três colunas: valor e prazo, dados e texto da IA, botões. As outras são faixas em quatro colunas, sem cartão, separadas pelo relógio. No pé, as encerradas há pouco.
- No celular: um resumo da fila em quatro colunas leva a cada solicitação; depois, uma embaixo da outra, com Negar à esquerda e Aprovar, mais largo, à direita.
- Vazia: o bloco em destaque ocupa a tela, com "Nenhum reembolso aguardando" em cima e uma frase embaixo. Sem limites nem prazo em números, porque o painel não os recebe.

**Histórico (Carla).**
- No computador: título e cinco filtros na mesma linha (período, pessoa, IA, decisão, ferramenta). Embaixo, a tabela, que rola por dentro, e o detalhe da linha escolhida num bloco de 328 px. O pé diz "Página 1" e tem "Mais novas" e "Mais antigas".
- No celular: filtros em duas colunas, com a ferramenta na largura toda; cada linha vira um item de quatro linhas, e o detalhe abre embaixo do item escolhido.
- Vazia (só em palavras): dentro da tabela, "Nada com estes filtros" e um botão "Limpar filtros".

**Bloqueios (Diego).**
- No computador: duas colunas, na proporção 1,15 para 0,95, com 48 px entre elas. À esquerda, "Bloquear agora" no bloco em destaque: tipo, alvo, motivo e botão. À direita, sem cartão, a quantidade de ativos em 80 px e a lista, com nome, situação, motivo, quem bloqueou e "Desbloquear", que abre o motivo obrigatório ali mesmo.
- No celular: o formulário primeiro e a lista embaixo.
- Vazia (só em palavras): "0" e "Ninguém está bloqueado", sem lista.

**Assistente (Ana e Bruno)** (só em palavras):
- Uma coluna de até 720 px, no meio. Em cima, o título "Assistente" e, à direita, "Hoje: 12.400 de 100.000 tokens", em texto suave. Com o modelo de demonstração, uma faixa de aviso diz isso.
- A mensagem da pessoa fica à direita, em cartão. O texto da IA fica à esquerda, com a mesma borda tracejada do texto não conferido e "Escrito pela IA" em cima.
- **O que foi feito** é o que mais aparece: um bloco em destaque por ação, com o valor em 38 px, o pedido e a situação escrita (concluído, aguardando aprovação, negado). Vem do Porteiro, e o bloco diz isso.
- Embaixo, sempre à vista, o campo de escrever, de até 5 linhas, com "Enviar" ao lado. Enter envia, Shift+Enter quebra a linha. Enquanto espera, o botão diz "Respondendo". "Começar de novo" é um botão só com borda, perto do título.
- Vazia: o bloco em destaque, como nas outras telas vazias, com "O que você precisa?" e três exemplos em que se clica para preencher o campo, sem enviar.
- No celular, igual, com o campo preso embaixo.

**Gastos (Carla e Bruno)** (só em palavras):
- No bloco em destaque, os tokens de hoje de todas as pessoas, em 80 px, e quantas pessoas usaram. Ao lado, o teto por pessoa.
- Embaixo, os filtros de período e de pessoa, iguais aos do histórico, e uma tabela: dia, pessoa, chamadas ao modelo, tokens e quanto do teto foi usado, com o número escrito e uma linha de 3 px, como a do relógio, na cor de espera a partir de 80%. "Estimado" escrito quando ainda não houve acerto.
- No celular, cada linha vira um item de três linhas. Vazia: "Ninguém usou o assistente neste período".

**Regras (Bruno, Elisa e Diego)** (só em palavras):
- Uma coluna de até 880 px. Em cima, o título "Regras" e, embaixo, em texto suave, desde quando valem e quem mudou e aprovou. À direita, "Propor mudança", só com borda.
- **Com proposta aberta**, o bloco em destaque vem primeiro: quem propôs e quando; cada mudança numa linha, com o nome do campo em palavras, o valor de antes em texto suave, o de depois em 38 px (19 px a partir da quarta mudança) e "libera mais", "restringe" ou "muda" escrito; o motivo, com a borda tracejada e "Escrito por" e o nome em cima. "Aprovar" e "Negar" separados, como em Aprovações. Para quem propôs, só "Retirar". Para quem não aprova, a frase "Espera a aprovação de outra pessoa".
- **As regras**, em texto corrido e curto, em três grupos separados por linha, sem cartões: "Limites", "Equipes" e "Telas". Cada equipe tem o nome em 19 px e, embaixo, frases como "Reembolsa até 200,00 € direto e até 1.000,00 € com aprovação da direção". O que só muda pelo arquivo diz isso, em texto suave.
- **Propor**: a mesma página, com os valores virando campos no lugar. IAs e equipes são nomes com um botão de tirar ao lado e um campo "Adicionar". Apagar uma equipe a tira também das telas. No pé, sempre à vista, quantas mudanças há, "Ver e enviar" e "Desistir". "Ver e enviar" mostra a lista do que muda e o motivo.
- **Mudanças anteriores**, no fim: uma linha por mudança, que abre o que mudou.
- No celular, tudo numa coluna, e o pé preso embaixo. Aprovar funciona bem no celular; propor também, sem prioridade.

**Em todas** (só em palavras):
- Carregando: o cabeçalho e o título aparecem logo, e o lugar do conteúdo fica reservado em cor de cartão, sem brilho passando.
- Erro: o aviso diz "Sistema fora do ar, tente de novo" ou "Login fora do ar", com um botão para tentar outra vez. Nenhuma ação aparece como feita.
- Sem permissão, ou sem telas nesta versão: a frase no bloco em destaque, como na tela vazia, e "Sair" no cabeçalho.

**Larguras.** Até 760 px vale a disposição do celular. De 761 a 1180 px, a fila fica em duas colunas, o detalhe do histórico desce para baixo da tabela e os filtros quebram a linha.

## Não fazer

- Branco puro ou quase branco em áreas grandes, em qualquer dos temas. O dono disse que dói a vista, principalmente num quarto escuro.
- Preto puro ou fundo azulado no escuro; texto branco.
- Verde, vermelho ou âmbar vivos, ou em áreas grandes. Cor cheia só em botão.
- Totais que contam o histórico inteiro: nem por decisão, nem no pé da tabela. São milhões de linhas, e a tela ficaria lenta.
- Cara de painel comum: quatro cartões de números iguais, menu lateral, gráfico de enfeite, cartão dentro de cartão, etiqueta colorida em tudo.
- Lista completa de pessoas, IAs ou ferramentas para escolher o que bloquear.
- Limites das regras escritos na tela vazia.
- Situação mostrada só por cor.
- Aprovar e Negar encostados.
- Campo, botão ou lista com a aparência padrão do navegador; letra ou ícone carregado de outro site.

## Decidido depois do desenho
O filtro de pessoa do Histórico é um campo com sugestões, e não uma lista completa. As sugestões vêm do servidor enquanto a pessoa escreve.
