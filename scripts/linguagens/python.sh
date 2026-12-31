# shellcheck shell=bash disable=SC2034
# Python com FastAPI e uv. Veja em scripts/partes.sh o que é cada item.
FERRAMENTAS="python@3.14.11 uv@0.14.0"
FONTES='\.py$'
TESTES='/(testes|migracoes)/'
CONTRATO='/test_contrato[^/]*\.py$'
EVALS='/evals_[^/]*\.py$' # o pytest só junta sozinho os test_*.py
CPD=python
TRAVA=uv.lock
PROTEGIDOS="ruff.toml mypy.ini"
FRONTEIRAS='
/app/servicos/ => ^\s*(from|import)\s+(app\.rotas|fastapi|starlette)\b => O serviço não conhece HTTP: levante uma exceção de app/modelos, e o main.py a transforma em resposta.
/app/dados/ => ^\s*(from|import)\s+app\.(rotas|servicos)\b => O banco não chama quem está acima: devolva o valor e deixe o serviço decidir.
/app/modelos/ => ^\s*(from|import)\s+(app\.(rotas|servicos)|fastapi)\b => A entidade não depende das camadas: mova a regra para app/servicos.
/app/rotas/ => ^\s*(from|import)\s+app\.dados\.(?!banco\b) => A rota não consulta o banco: chame app/servicos e passe a Sessao.
'
export UV_PYTHON_DOWNLOADS=never
# O SQLAlchemy quer o nome da biblioteca junto do nome do banco.
ambiente() {
  case ${DATABASE_URL:-} in
    postgresql:*) DATABASE_URL=postgresql+psycopg:${DATABASE_URL#*:} ;;
    mysql:*) DATABASE_URL=mysql+pymysql:${DATABASE_URL#*:} ;;
  esac
}
migrar() { [ ! -f alembic.ini ] || uv run --frozen alembic upgrade head; }
preparar() { uv sync --frozen --quiet; }
verificar() {
  uv run --frozen ruff check . && uv run --frozen ruff format --check . && uv run --frozen mypy . &&
    uv run --frozen pytest -q --cov=app --cov-report=json:.cobertura.json '--ignore-glob=*/test_contrato*'
}
testar() { uv run --frozen pytest -q -x '--ignore-glob=*/test_contrato*'; }
contrato() { find testes -name 'test_contrato*.py' -print0 | xargs -0 uv run --frozen pytest -q; }
rotas() {
  uv run --frozen python -c '
from app.main import app
for r in app.routes:
    if getattr(r, "path", "") not in ("/openapi.json", "/docs", "/docs/oauth2-redirect", "/redoc"):
        for metodo in sorted(getattr(r, "methods", None) or []):
            if metodo != "HEAD": print(metodo, r.path)'
}
evals() { find testes -name 'evals_*.py' -print0 | xargs -0 uv run --frozen pytest -q; }
cobertura() { jq -r '.totals.percent_covered * 100 | floor' .cobertura.json; }
construir() { :; }
subir() { uv run --frozen uvicorn app.main:app --host 0.0.0.0 --port "$1"; }
