# Python (FastAPI)

## Comandos
Todos pela raiz do projeto, com `scripts/rodar.sh <pasta>` na frente, que já liga o banco e o ambiente.

- Um teste só: `uv run pytest testes/test_x.py::test_nome -q`
- Formatar: `uv run ruff format .`
- Dependência nova: `uv add <pacote>`. Pacote com menos de 7 dias é recusado de propósito.

## Onde fica cada coisa
| Lugar | Conteúdo | Pode chamar |
|---|---|---|
| `app/main.py` | cria a aplicação e inclui as rotas | `rotas` |
| `app/rotas/` | rotas HTTP e modelos de entrada e saída | `servicos` |
| `app/servicos/` | regras de negócio; não conhece HTTP | `dados`, `modelos` |
| `app/dados/` | banco e serviços externos | `modelos` |
| `app/modelos/` | entidades e exceções do domínio | nada |

## Padrões
- Tudo com tipo: o mypy roda no modo estrito.
- Entrada e saída das rotas são modelos do Pydantic, nunca a entidade.
- Erro de negócio é exceção própria, transformada em resposta HTTP num só lugar, no `main.py`.
- Pedido com mais de 1 MB é recusado (`max_body_size`, no `main.py`). Vai receber arquivo? Aumente ali, para o tamanho que está no SPEC.

## Testes
- Pela rota, com `TestClient`. Teste de unidade em `servicos/` só para regra com muitos casos.

## Contrato
Esta parte chama outra do projeto? O endereço vem em `URL_<PASTA>`, por exemplo `URL_ESTOQUE`. Nos testes comuns, use uma imitação dela. E escreva um teste que fale com a de verdade, em `testes/test_contrato_<outra>.py`: chame o mesmo código que a aplicação usa e confira cada campo que ela lê.

Ele só roda com o projeto inteiro no ar, por `scripts/contrato.sh`, que o `scripts/verificar.sh` já chama. O banco da outra parte começa vazio: crie pela rota dela o que for consultar.
