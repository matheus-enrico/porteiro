# SPEC: porteiro

Situação: rascunho <!-- mude para "aprovado em AAAA-MM-DD" quando concordar com tudo -->

## 1. Objetivo
O problema que o sistema resolve, em 2 ou 3 frases.

Pronto quando (o que dá para ver de fora, com a aplicação rodando, sem olhar código nem teste):
- [ ] <quem> consegue <fazer o quê>, do começo ao fim

## 2. Fora do escopo
O que não será feito agora.

## 3. Stack
As partes do projeto e a linguagem de cada uma, com o motivo da escolha. As mesmas de `partes.json`.

## 4. Funcionalidades

### 4.1 <funcionalidade>
O que faz, em poucas linhas.

Critérios de aceite:
- [ ] <entrada> resulta em <saída>
- [ ] <erro esperado> resulta em <resposta>

### Caminhos que cruzam funções
De 2 a 5 histórias em que uma função mexe no que a outra usa. É onde mais se erra.
- [ ] <pessoa faz isto numa tela, aquilo em outra> resulta em <o que ela vê>

## 5. Integrações
Serviços externos, como são chamados e o que acontece quando falham.

## 6. Dados e endpoints
Entidades principais, com os campos, e as rotas da API.
Com mais de uma parte: quem chama quem, por qual rota, com que campos, e o que a pessoa vê se a outra estiver fora do ar.

## 7. Segurança
Autenticação, dados sensíveis e regras obrigatórias.

Com login, quem pode o quê. Função que não está aqui não existe:

| Função | Quem pode | De quem é o que ela mostra ou muda |
|---|---|---|
| <ver um pedido> | <cliente, gerência> | <cliente: só os dele. Gerência: todos> |

## 8. Qualidade
Testes exigidos e cobertura mínima (padrão da esteira: 80% das linhas, em cada parte).
Requisitos não funcionais, com número: tempo de resposta, volume (quantos itens uma lista terá em um ano), disponibilidade. Só os que importam para este projeto.

## 9. Perguntas em aberto
O que ainda precisa ser decidido. Deve estar vazia quando o SPEC for aprovado.
