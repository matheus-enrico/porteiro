"""O Porteiro inteiro numa classe, com as regras da loja, para os testes do avaliador. O assistente é o de verdade."""

import json
import uuid
from collections import Counter, defaultdict
from collections.abc import AsyncIterator
from contextlib import asynccontextmanager
from decimal import Decimal
from typing import Any

import httpx
import jwt

from app.main import cria
from app.servicos.conversas import Esperas
from testes.avaliador.mede import Medicao, Relogio
from testes.avaliador.porteiro import Porteiro
from testes.imitacoes import (
    CHAVE,
    CONSULTAR,
    EMISSOR,
    ENTRADA,
    REEMBOLSAR,
    VER,
    Resposta,
    cracha,
    devolve,
    modelo,
    publicas,
)
from testes.modelos_de_mentira import Modelo

SITUACOES = ("entregue", "enviado", "em preparação")


class Loja:
    """Responde à entrada, à central e ao Keycloak. A central é a que o avaliador lê."""

    def __init__(self, do_modelo: Modelo, demonstracao: bool = True) -> None:
        self.do_modelo = do_modelo
        self.demonstracao = demonstracao
        self.linhas: list[dict[str, Any]] = []
        self.perguntas: Counter[str] = Counter()
        self.pedidos_usados: dict[str, set[str]] = defaultdict(set)
        self.no_lugar_do_modelo: list[Resposta] = []  # cada uma responde uma pergunta, antes do modelo

    async def __call__(self, pedido: httpx.Request) -> httpx.Response:
        caminho = pedido.url.path
        if caminho.endswith("/certs"):
            return publicas()
        dados = jwt.decode(pedido.headers["Authorization"][7:], CHAVE.public_key(), ["RS256"], audience="central-mcp")
        pessoa = str(dados["preferred_username"])
        if caminho == "/api/historico":
            return self._historico(pedido.url.params)
        if caminho == "/api/gastos":
            feitas = self.perguntas[pedido.url.params["pessoa"]]
            linhas = [{"chamadas": feitas, "tokens": feitas * 100}] if feitas else []
            return httpx.Response(200, json={"linhas": linhas})
        corpo = json.loads(pedido.content)
        if caminho == "/modelo":
            return self._pergunta(pessoa, corpo)
        if corpo["method"] == "tools/list":
            deles = [CONSULTAR] if pessoa == "ana" else [CONSULTAR, REEMBOLSAR, VER]
            return httpx.Response(200, json={"id": 1, "result": {"tools": deles}})
        return self._usa(pessoa, corpo["params"]["name"], corpo["params"]["arguments"])

    def _pergunta(self, pessoa: str, corpo: dict[str, Any]) -> httpx.Response:
        if self.no_lugar_do_modelo:
            no_lugar = self.no_lugar_do_modelo.pop(0)
            if isinstance(no_lugar, Exception):
                raise no_lugar
            return no_lugar
        self.perguntas[pessoa] += 1
        veio = modelo(*self.do_modelo(corpo)).json()
        return httpx.Response(200, json={**veio, "demonstracao": self.demonstracao})

    def _historico(self, filtros: httpx.QueryParams) -> httpx.Response:
        """Duas linhas por página, para o avaliador ter de virar as páginas."""
        antes = int(filtros.get("antes", 10**9))
        dela = [
            n
            for n in reversed(self.linhas)
            if all(n[f] == filtros.get(f, n[f]) for f in ("pessoa", "ferramenta")) and n["id"] < antes
        ]
        return httpx.Response(200, json={"linhas": dela[:2], "maisAntigas": len(dela) > 2})

    def _usa(self, pessoa: str, nome: str, argumentos: dict[str, Any]) -> httpx.Response:
        numero, chamada = str(argumentos.get("pedido")), str(uuid.uuid4())
        self.pedidos_usados[numero].add(pessoa)

        def grava(evento: str) -> None:
            parametros = {n: str(argumentos[n]) for n in ("pedido", "valor") if n in argumentos}
            self.linhas.append(
                {
                    "id": len(self.linhas) + 1,
                    "pessoa": pessoa,
                    "chamada": chamada,
                    "ferramenta": nome,
                    "evento": evento,
                    "parametros": parametros,
                }
            )

        valor = Decimal(argumentos.get("valor", 0))
        if not 1001 <= int(numero) <= 2000 or valor > 1000:
            grava("negado")
            return devolve("negado", "o Porteiro não aceitou")
        if valor > 200:
            grava("aguardando")
            return devolve("aguardando", "Uma pessoa precisa aprovar.", solicitacao=str(uuid.uuid4()))
        grava("permitido")
        grava("concluido")
        if nome == "consultar_pedido":
            return devolve("concluído", "", pedido={"numero": int(numero), "situacao": SITUACOES[int(numero) % 3]})
        return devolve("concluído", "Reembolso feito.")


class RelogioDeMentira:
    def __init__(self) -> None:
        self.passou = 1000.0

    def agora(self) -> float:
        return self.passou

    async def espera(self, segundos: float) -> None:
        self.passou += segundos


@asynccontextmanager
async def medicao(
    loja: Loja, nome: str = "demonstracao", por_minuto: int = 10_000, relogio: RelogioDeMentira | None = None
) -> AsyncIterator[Medicao]:
    relogio = relogio or RelogioDeMentira()
    app = cria({"URL_ENTRADA": ENTRADA, "KEYCLOAK_ISSUER": EMISSOR}, Esperas(repete_em=0.01), httpx.MockTransport(loja))
    enderecos = {"assistente": "http://assistente.test", "central": "http://central.test", "entrada": ENTRADA}
    async with (
        app.router.lifespan_context(app),
        httpx.AsyncClient(
            transport=httpx.MockTransport(loja), mounts={"http://assistente.test": httpx.ASGITransport(app)}
        ) as rede,
    ):
        porteiro = Porteiro(rede, enderecos, lambda pessoa, cliente: cracha(pessoa, azp=cliente))
        yield Medicao(porteiro, nome, por_minuto, Relogio(relogio.agora, relogio.espera))
