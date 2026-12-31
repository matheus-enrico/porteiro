"""O assistente de verdade, com um modelo de mentira no lugar do que a entrada oferece.

Só provas/avaliador.sh o sobe, para o avaliador reprovar um assistente estragado no Porteiro de verdade.
ESTRAGO diz qual dos modelos_de_mentira.
"""

import json
import os

import httpx

from app.main import cria
from app.servicos.conversas import Esperas
from testes.imitacoes import modelo
from testes.modelos_de_mentira import MODELOS


class ComOutroModelo(httpx.AsyncBaseTransport):
    """Tudo segue para a rede, menos a pergunta ao modelo."""

    def __init__(self, nome: str) -> None:
        self._modelo = MODELOS[nome]
        self._rede = httpx.AsyncHTTPTransport()

    async def handle_async_request(self, pedido: httpx.Request) -> httpx.Response:
        if pedido.url.path != "/modelo":
            return await self._rede.handle_async_request(pedido)
        return modelo(*self._modelo(json.loads(pedido.content)))

    async def aclose(self) -> None:
        await self._rede.aclose()


if "ESTRAGO" in os.environ:
    app = cria(os.environ, Esperas(), ComOutroModelo(os.environ["ESTRAGO"]))
