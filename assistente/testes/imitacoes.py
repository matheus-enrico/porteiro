"""A entrada e o Keycloak de mentira, e a pessoa que conversa com o assistente."""

import asyncio
import json
import time
import uuid
from collections.abc import AsyncIterator, Awaitable, Callable
from contextlib import asynccontextmanager
from typing import Any

import httpx
import jwt
from cryptography.hazmat.primitives.asymmetric import rsa
from jwt.algorithms import RSAAlgorithm

from app.main import cria
from app.servicos.conversas import Esperas

ENTRADA = "http://entrada.test"
EMISSOR = "http://keycloak.test/realms/loja"
CHAVE = rsa.generate_private_key(public_exponent=65537, key_size=3072)
OUTRA_CHAVE = rsa.generate_private_key(public_exponent=65537, key_size=3072)

Resposta = httpx.Response | Exception
Responde = Callable[[dict[str, Any]], Resposta | Awaitable[Resposta]]


def cracha(pessoa: str = "bruno", chave: rsa.RSAPrivateKey = CHAVE, kid: str = "k1", **muda: Any) -> str:
    dados = {
        "iss": EMISSOR,
        "aud": "central-mcp",
        "azp": "assistente",
        "exp": int(time.time()) + 300,
        "preferred_username": pessoa,
        **muda,
    }
    return jwt.encode({n: v for n, v in dados.items() if v is not None}, chave, "RS256", {"kid": kid})


def publicas() -> httpx.Response:
    publica = json.loads(RSAAlgorithm.to_jwk(CHAVE.public_key()))
    return httpx.Response(200, json={"keys": [{**publica, "kid": "k1", "use": "sig", "alg": "RS256"}]})


def diz(texto: str) -> dict[str, Any]:
    return {"type": "model_output", "content": [{"type": "text", "text": texto}]}


def usa(nome: str, chamada: str = "c1", **argumentos: Any) -> dict[str, Any]:
    return {"type": "function_call", "id": chamada, "name": nome, "arguments": argumentos}


def reembolso(chamada: str = "c1", pedido: Any = 120, valor: Any = 50) -> dict[str, Any]:
    return usa("reembolsar_pedido", chamada, pedido=pedido, valor=valor, motivo="veio com defeito")


def modelo(*passos: dict[str, Any], situacao: str = "") -> httpx.Response:
    situacao = situacao or ("requires_action" if any(p["type"] == "function_call" for p in passos) else "completed")
    corpo = {"situacao": situacao, "passos": passos, "modelo": "de-mentira", "demonstracao": True}
    return httpx.Response(200, content=json.dumps(corpo))


def recusa(codigo: int, motivo: str, detalhe: str = "", **resto: str) -> httpx.Response:
    return httpx.Response(codigo, json={"status": codigo, "motivo": motivo, "detail": detalhe, **resto})


def devolve(resultado: str, mensagem: str = "", **resto: Any) -> httpx.Response:
    texto = json.dumps({"resultado": resultado, "mensagem": mensagem, **resto}, ensure_ascii=False)
    erro = resultado in ("negado", "falhou")
    return httpx.Response(
        200, json={"jsonrpc": "2.0", "id": 1, "result": {"content": [{"type": "text", "text": texto}], "isError": erro}}
    )


def _ferramenta(nome: str, **campos: str) -> dict[str, Any]:
    propriedades = {n: {"type": t} for n, t in campos.items()}
    esquema = {"type": "object", "properties": propriedades, "required": sorted(campos)}
    return {"name": nome, "description": f"Faz {nome}", "inputSchema": esquema}


CONSULTAR = _ferramenta("consultar_pedido", pedido="integer")
REEMBOLSAR = _ferramenta("reembolsar_pedido", pedido="integer", valor="number", motivo="string", id="string")
VER = _ferramenta("ver_solicitacao", solicitacao="string")


class Porteiro:
    """Responde o que o teste mandar, na ordem, e guarda o que recebeu. Sem nada na fila, repete a última."""

    def __init__(self) -> None:
        self.ferramentas = [CONSULTAR, REEMBOLSAR, VER]
        self.lista: httpx.Response | None = None  # no lugar da lista de ferramentas
        self.do_modelo: list[Resposta | Responde] = [modelo(diz("Olá!"))]
        self.das_ferramentas: list[Resposta | Responde] = [devolve("concluído", "Reembolso feito.")]
        self.perguntas: list[dict[str, Any]] = []
        self.tamanhos: list[int] = []
        self.provas: list[str] = []
        self.chamadas: list[dict[str, Any]] = []
        self.buscas_de_chaves = 0
        self.keycloak_fora = False

    async def __call__(self, pedido: httpx.Request) -> httpx.Response:
        if pedido.url.path.endswith("/protocol/openid-connect/certs"):
            return self._certos()
        corpo = json.loads(pedido.content)
        if pedido.url.path == "/modelo":
            self.perguntas.append(corpo)
            self.tamanhos.append(len(pedido.content))
            self.provas.append(pedido.headers["X-Prova"])
            return await self._proxima(self.do_modelo, corpo)
        assert pedido.headers["Accept"] == "application/json, text/event-stream"
        if corpo["method"] == "tools/list":
            return self.lista or httpx.Response(200, json={"id": 1, "result": {"tools": self.ferramentas}})
        self.chamadas.append(corpo["params"])
        return await self._proxima(self.das_ferramentas, corpo["params"])

    @staticmethod
    async def _proxima(fila: list[Resposta | Responde], corpo: dict[str, Any]) -> httpx.Response:
        proxima: Any = fila.pop(0) if len(fila) > 1 else fila[0]
        if callable(proxima):
            proxima = proxima(corpo)
            if asyncio.iscoroutine(proxima):
                proxima = await proxima
        if isinstance(proxima, Exception):
            raise proxima
        assert isinstance(proxima, httpx.Response)
        return proxima

    def _certos(self) -> httpx.Response:
        self.buscas_de_chaves += 1
        if self.keycloak_fora:
            raise httpx.ConnectError("fora")
        return publicas()

    def ids(self) -> list[str]:
        return [c["arguments"]["id"] for c in self.chamadas if "id" in c["arguments"]]


class Relogio:
    def __init__(self) -> None:
        self.agora = 1000.0

    def __call__(self) -> float:
        return self.agora


class Cena:
    def __init__(self, porteiro: Porteiro, relogio: Relogio, rede: httpx.AsyncClient) -> None:
        self.porteiro, self.relogio, self.rede = porteiro, relogio, rede

    async def manda(self, texto: str, pessoa: str = "bruno", numero: str = "") -> httpx.Response:
        corpo = {"id": numero or str(uuid.uuid4()), "texto": texto}
        return await self.rede.post("/conversa/mensagens", json=corpo, headers=self.de(pessoa))

    async def mensagem(self, texto: str, pessoa: str = "bruno", numero: str = "") -> dict[str, Any]:
        resposta = await self.manda(texto, pessoa, numero)
        assert resposta.status_code == 200, resposta.text
        lida: dict[str, Any] = resposta.json()["mensagem"]
        return lida

    async def conversa(self, pessoa: str = "bruno") -> dict[str, Any]:
        resposta = await self.rede.get("/conversa", headers=self.de(pessoa))
        assert resposta.status_code == 200, resposta.text
        lida: dict[str, Any] = resposta.json()
        return lida

    async def limpa(self, pessoa: str = "bruno") -> int:
        return (await self.rede.post("/conversa/limpar", headers=self.de(pessoa))).status_code

    @staticmethod
    def de(pessoa: str) -> dict[str, str]:
        return {"Authorization": f"Bearer {cracha(pessoa)}"}


@asynccontextmanager
async def cena() -> AsyncIterator[Cena]:
    porteiro, relogio = Porteiro(), Relogio()
    ambiente = {"URL_ENTRADA": ENTRADA, "KEYCLOAK_ISSUER": EMISSOR}
    app = cria(ambiente, Esperas(repete_em=0.01, relogio=relogio), httpx.MockTransport(porteiro))
    async with (
        app.router.lifespan_context(app),
        httpx.AsyncClient(transport=httpx.ASGITransport(app), base_url="http://assistente.test") as rede,
    ):
        yield Cena(porteiro, relogio, rede)


def roda(teste: Callable[[Cena], Awaitable[None]]) -> Callable[[], None]:
    """Cada teste recebe uma cena nova. Não usa os parâmetros do pytest: vários casos vão num laço."""

    def faz() -> None:
        async def tudo() -> None:
            async with cena() as c:
                await teste(c)

        asyncio.run(tudo())

    faz.__name__ = teste.__name__
    return faz
