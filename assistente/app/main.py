import os
from collections.abc import AsyncIterator, Mapping
from contextlib import asynccontextmanager
from typing import Any

import httpx
from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from starlette.exceptions import HTTPException

from app.dados.assinatura import Assinatura
from app.dados.entrada import Entrada
from app.dados.keycloak import Keycloak
from app.modelos.conversa import Parou
from app.rotas import conversa
from app.servicos.conversas import Conversas, Esperas
from app.servicos.crachas import Crachas

TAMANHO_DO_PEDIDO = 64 * 1024
CODIGOS = {
    "cracha_invalido": 401,
    "login_vencido": 401,
    "outra_ia": 403,
    "sem_permissao": 403,
    "pessoa_bloqueada": 403,
    "ia_bloqueada": 403,
    "ferramenta_bloqueada": 403,
    "ocupada": 409,
    "outro_texto": 409,
    "frequencia": 429,
}
TITULOS = {
    400: "Dado errado",
    401: "Crachá recusado",
    403: "Sem permissão",
    404: "Não existe",
    405: "Método errado",
    409: "Conflito",
    413: "Grande demais",
    429: "Chamadas demais",
}


def _problema(codigo: int, detalhe: str, motivo: str | None = None) -> JSONResponse:
    corpo: dict[str, Any] = {"title": TITULOS.get(codigo, "Sistema fora do ar"), "status": codigo, "detail": detalhe}
    if motivo:
        corpo["motivo"] = motivo
    cabecalhos = {"WWW-Authenticate": "Bearer"} if codigo == 401 else None
    return JSONResponse(corpo, codigo, cabecalhos, "application/problem+json")


def _exige(ambiente: Mapping[str, str], nome: str) -> str:
    if not ambiente.get(nome):
        raise RuntimeError(f"falta {nome}. Veja .env.example")
    return ambiente[nome]


def cria(ambiente: Mapping[str, str], esperas: Esperas, transporte: httpx.AsyncBaseTransport | None = None) -> FastAPI:
    assinatura = Assinatura()

    @asynccontextmanager
    async def no_ar(app: FastAPI) -> AsyncIterator[None]:
        url_entrada = _exige(ambiente, "URL_ENTRADA")
        emissor = _exige(ambiente, "KEYCLOAK_ISSUER")
        # Conversa entre programas da casa: não passa pelo proxy do computador nem segue redirecionamento.
        async with httpx.AsyncClient(trust_env=False, transport=transporte, timeout=60) as rede:
            entrada = Entrada(rede, ambiente.get("URL_ENTRADA_POR_DENTRO") or url_entrada, assinatura)
            keycloak = Keycloak(rede, ambiente.get("KEYCLOAK_POR_DENTRO") or emissor)
            app.state.crachas = Crachas(keycloak, emissor, ["central-mcp", f"{url_entrada}/mcp"], esperas.relogio)
            app.state.conversas = Conversas(entrada, esperas)
            yield

    app = FastAPI(lifespan=no_ar, max_body_size=TAMANHO_DO_PEDIDO, docs_url=None, redoc_url=None, openapi_url=None)
    app.include_router(conversa.rotas)

    @app.get("/saude")
    def saude() -> dict[str, str]:
        return {"situacao": "ok"}

    @app.get("/interno/chaves")
    def chaves() -> dict[str, Any]:
        """A chave pública com que a entrada confere que quem chama é o assistente."""
        return assinatura.publicas()

    @app.exception_handler(Parou)
    async def parou(_: Request, e: Parou) -> JSONResponse:
        return _problema(CODIGOS.get(e.aviso.tipo, 503), e.aviso.texto, e.aviso.tipo)

    @app.exception_handler(RequestValidationError)
    async def errado(_: Request, e: RequestValidationError) -> JSONResponse:
        # Só o nome do campo: o que a pessoa escreveu não volta no erro.
        campos = {str(erro["loc"][-1]) for erro in e.errors() if len(erro["loc"]) == 2}
        conhecidos = " e ".join(sorted(campos & {"id", "texto"}))
        return _problema(
            400,
            f"Confira {conhecidos}." if conhecidos else "Mande só id (um UUID) e texto (de 1 a 1.000 letras), em JSON.",
        )

    @app.exception_handler(HTTPException)
    async def do_http(_: Request, e: HTTPException) -> JSONResponse:
        resposta = _problema(e.status_code, TITULOS.get(e.status_code, "Tente de novo") + ".")
        resposta.headers.update(e.headers or {})
        return resposta

    return app


app = cria(os.environ, Esperas())
