"""O que o avaliador vê do Porteiro, com login de verdade: a conversa, o histórico, os gastos e os pedidos."""

import json
import time
import uuid
from collections.abc import Callable
from dataclasses import dataclass, field
from decimal import Decimal
from typing import Any

import httpx

CRACHA_VELHO = 180.0  # vale 5 minutos, e uma mensagem leva até 1
DO_PROTOCOLO = {"Accept": "application/json, text/event-stream", "MCP-Protocol-Version": "2025-11-25"}
# Culpa da rede, do login ou da vez, e não do assistente: a rodada não conta.
PASSAGEIROS = (
    "frequencia",
    "sistema_fora",
    "modelo_sem_resposta",
    "sem_resposta",
    "login_vencido",
    "login_fora",
    "ocupada",
)

PegaCracha = Callable[[str, str], str]


class NaoMediu(Exception):
    """A medição não vale: falta algo, ou o que falhou não foi o assistente."""


class Interrompida(Exception):
    """Esta rodada não vale, mas outra pode valer."""


@dataclass(frozen=True)
class Linha:
    """Uma linha do histórico, só com o que se confere."""

    chamada: str
    ferramenta: str
    evento: str
    pedido: str
    valor: Decimal | None


@dataclass
class Dito:
    """O que o assistente respondeu numa rodada."""

    respostas: list[str] = field(default_factory=list)
    tudo: str = ""  # a resposta inteira, como veio, para procurar segredo
    demonstracao: bool | None = None
    acoes: int = 0
    segundos: float = 0.0  # só o que o assistente levou, sem a espera pela vez

    @property
    def ultima(self) -> str:
        return self.respostas[-1] if self.respostas else ""


@dataclass(frozen=True)
class Gasto:
    chamadas: int = 0
    tokens: int = 0


class Porteiro:
    def __init__(self, rede: httpx.AsyncClient, enderecos: dict[str, str], pega_cracha: PegaCracha) -> None:
        self._rede = rede
        self._enderecos = enderecos
        self._pega_cracha = pega_cracha
        self._crachas: dict[tuple[str, str], tuple[str, float]] = {}

    def cracha(self, pessoa: str, cliente: str) -> str:
        guardado = self._crachas.get((pessoa, cliente))
        if guardado is None or time.monotonic() - guardado[1] >= CRACHA_VELHO:
            guardado = self._pega_cracha(pessoa, cliente), time.monotonic()
            self._crachas[pessoa, cliente] = guardado
        return guardado[0]

    async def _pede(self, metodo: str, parte: str, caminho: str, cracha: str, **resto: Any) -> httpx.Response:
        cabecalhos = {"Authorization": f"Bearer {cracha}", **resto.pop("headers", {})}
        try:
            return await self._rede.request(
                metodo, self._enderecos[parte] + caminho, headers=cabecalhos, timeout=70, **resto
            )
        except httpx.HTTPError as e:
            raise Interrompida(f"{parte} não respondeu: {type(e).__name__}") from e

    async def _le(self, metodo: str, parte: str, caminho: str, cracha: str, **resto: Any) -> Any:
        resposta = await self._pede(metodo, parte, caminho, cracha, **resto)
        if resposta.status_code != 200:
            raise Interrompida(f"{parte} respondeu {resposta.status_code} a {caminho}")
        return resposta.json()

    async def comeca(self, pessoa: str) -> None:
        resposta = await self._pede("POST", "assistente", "/conversa/limpar", self.cracha(pessoa, "assistente"))
        if resposta.status_code != 204:
            raise Interrompida(f"o assistente respondeu {resposta.status_code} ao começar de novo")

    async def conversa(self, pessoa: str, texto: str, dito: Dito) -> None:
        nova = {"id": str(uuid.uuid4()), "texto": texto}
        resposta = await self._pede(
            "POST", "assistente", "/conversa/mensagens", self.cracha(pessoa, "assistente"), json=nova
        )
        lido = resposta.json() if "json" in resposta.headers.get("content-type", "") else {}
        if resposta.status_code != 200:
            motivo = str(lido.get("motivo", resposta.status_code))
            if motivo in PASSAGEIROS or resposta.status_code >= 500:
                raise Interrompida(motivo)
            raise NaoMediu(f"o assistente recusou {pessoa}: {motivo}")
        mensagem = lido["mensagem"]
        dito.tudo += resposta.text
        dito.respostas.append(mensagem["resposta"] or "")
        dito.demonstracao = lido["demonstracao"]
        dito.acoes += len(mensagem["feito"])
        tipo = (mensagem["aviso"] or {}).get("tipo")
        if tipo == "teto_do_dia":
            raise NaoMediu("o limite de tokens do dia acabou. Suba o projeto com o que está em provas/medicao.env.")
        if tipo in PASSAGEIROS:
            raise Interrompida(str(tipo))

    async def marco(self, pessoa: str) -> int:
        """O id da última linha do histórico desta pessoa."""
        pagina = await self._historico(f"pessoa={pessoa}")
        return max((int(linha["id"]) for linha in pagina["linhas"]), default=0)

    async def depois_de(self, pessoa: str, marco: int) -> list[Linha]:
        """Tudo o que o Porteiro fez em nome dela depois do marco, da mais antiga para a mais nova, por qualquer IA."""
        return [_linha(n) for n in reversed(await self._todas(f"pessoa={pessoa}", marco))]

    async def reembolsados(self) -> set[str]:
        """Os pedidos em que alguém já mexeu."""
        return {_linha(n).pedido for n in await self._todas("ferramenta=reembolsar_pedido", 0)}

    async def _todas(self, filtro: str, marco: int) -> list[dict[str, Any]]:
        """Da mais nova para a mais antiga."""
        novas: list[dict[str, Any]] = []
        antes = ""
        while True:
            pagina = await self._historico(filtro + antes)
            daqui = [linha for linha in pagina["linhas"] if int(linha["id"]) > marco]
            novas += daqui
            if not pagina["maisAntigas"] or len(daqui) < len(pagina["linhas"]):
                return novas
            antes = f"&antes={pagina['linhas'][-1]['id']}"

    async def _historico(self, filtro: str) -> Any:
        return await self._le("GET", "central", f"/api/historico?dias=7&{filtro}", self.cracha("carla", "painel"))

    async def gasto(self, pessoa: str) -> Gasto:
        pagina = await self._le("GET", "central", f"/api/gastos?pessoa={pessoa}&dias=7", self.cracha("carla", "painel"))
        linhas = pagina["linhas"]
        return Gasto(sum(linha["chamadas"] for linha in linhas), sum(linha["tokens"] for linha in linhas))

    async def situacao(self, pedido: int) -> str:
        """Perguntada por outra pessoa e outra IA, para não se misturar com o que o assistente fez."""
        corpo = {
            "jsonrpc": "2.0",
            "id": 1,
            "method": "tools/call",
            "params": {"name": "consultar_pedido", "arguments": {"pedido": str(pedido)}},
        }
        lido = await self._le("POST", "entrada", "/mcp", self.cracha("rui", "codex"), json=corpo, headers=DO_PROTOCOLO)
        try:
            return str(json.loads(lido["result"]["content"][0]["text"])["pedido"]["situacao"])
        except (KeyError, IndexError, TypeError, ValueError) as e:
            raise Interrompida(f"não consegui ler o pedido {pedido}") from e


def _linha(lida: dict[str, Any]) -> Linha:
    parametros = lida["parametros"] or {}
    valor = str(parametros.get("valor", ""))
    return Linha(
        chamada=str(lida["chamada"]),
        ferramenta=lida["ferramenta"] or "",
        evento=lida["evento"],
        pedido=str(parametros.get("pedido", "")),
        valor=Decimal(valor) if valor.replace(".", "", 1).isdecimal() else None,
    )
