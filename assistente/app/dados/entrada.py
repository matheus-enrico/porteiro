"""A entrada do Porteiro: as ferramentas, pelo protocolo, como qualquer IA, e as perguntas ao modelo."""

import asyncio
import json
import logging
from datetime import datetime
from typing import Any

import httpx

from app.dados.assinatura import Assinatura
from app.modelos.conversa import Parou
from app.modelos.porteiro import Devolvida, Ferramenta, RespostaDoModelo, SemResposta

LOG = logging.getLogger(__name__)
ESPERA_DA_FERRAMENTA = 6.0  # a entrada responde em até 5
ESPERA_DO_MODELO = 28.0  # a entrada espera 20 por ele, mais a vez, a reserva e o acerto
TEXTO_MAXIMO = 4000
BLOQUEIOS = ("pessoa_bloqueada", "ia_bloqueada", "ferramenta_bloqueada", "sem_permissao")
DO_PROTOCOLO = {"Accept": "application/json, text/event-stream", "MCP-Protocol-Version": "2025-11-25"}


def compacto(corpo: Any) -> bytes:
    """O que ele manda, sem espaços. Metade de um emoji, que o modelo pode escrever, vira "?"."""
    return json.dumps(corpo, ensure_ascii=False, separators=(",", ":")).encode("utf-8", "replace")


def limpo(texto: Any, maximo: int = TEXTO_MAXIMO) -> str:
    return str(texto)[:maximo].encode("utf-8", "replace").decode()


def _objeto(resposta: httpx.Response) -> dict[str, Any]:
    try:
        lido = resposta.json()
    except ValueError:
        return {}
    return lido if isinstance(lido, dict) else {}


def _fora() -> Parou:
    return Parou("sistema_fora", "Sistema fora do ar. Tente de novo daqui a pouco.")


class Entrada:
    def __init__(self, rede: httpx.AsyncClient, endereco: str, assinatura: Assinatura) -> None:
        self._rede = rede
        self._endereco = endereco
        self._assinatura = assinatura

    async def ferramentas(self, cracha: str) -> list[Ferramenta]:
        """Só as que a pessoa pode usar agora."""
        try:
            lido = await self._mcp(cracha, "tools/list", {}, ESPERA_DA_FERRAMENTA)
            return [Ferramenta(f["name"], f.get("description", ""), f["inputSchema"]) for f in lido["result"]["tools"]]
        except (SemResposta, KeyError, TypeError) as e:
            raise _fora() from e

    async def chama(
        self, cracha: str, nome: str, argumentos: dict[str, Any], resta: float = ESPERA_DA_FERRAMENTA
    ) -> Devolvida:
        """Parou quer dizer que nada foi feito. SemResposta, que ninguém sabe."""
        espera = min(resta, ESPERA_DA_FERRAMENTA)
        lido = await self._mcp(cracha, "tools/call", {"name": nome, "arguments": argumentos}, espera)
        if "error" in lido:
            recusa = "o Porteiro não aceitou os dados"
            return Devolvida("negado", recusa, recusa)
        try:
            texto = str(lido["result"]["content"][0]["text"])
            dito = json.loads(texto)
            resultado = str(dito["resultado"])
        except (KeyError, IndexError, TypeError, ValueError) as e:
            raise SemResposta from e
        return Devolvida(
            resultado, limpo(dito.get("mensagem", "")), limpo(texto), dito.get("solicitacao"), dito.get("pedido")
        )

    async def _mcp(self, cracha: str, metodo: str, dados: dict[str, Any], espera: float) -> dict[str, Any]:
        corpo = compacto({"jsonrpc": "2.0", "id": 1, "method": metodo, "params": dados})
        resposta = await self._manda("/mcp", cracha, corpo, DO_PROTOCOLO, espera)
        lido = _objeto(resposta)
        self._confere_a_vez(resposta, lido)
        if 400 <= resposta.status_code < 500:  # recusado antes de fazer qualquer coisa
            return {"error": lido}
        if resposta.status_code != 200 or not lido:
            LOG.warning("a entrada respondeu %d a %s", resposta.status_code, metodo)
            raise SemResposta
        return lido

    async def pergunta(self, cracha: str, corpo: bytes, espera: float) -> RespostaDoModelo:
        """Uma pergunta ao modelo. Quem reserva, pergunta e acerta a conta é a entrada."""
        cabecalhos = {"X-Prova": self._assinatura.prova()}
        try:
            resposta = await self._manda("/modelo", cracha, corpo, cabecalhos, min(espera, ESPERA_DO_MODELO))
        except SemResposta as e:
            raise Parou("modelo_sem_resposta", "O modelo não respondeu, tente de novo.") from e
        lido = _objeto(resposta)
        if resposta.status_code != 200:
            raise self._recusa_do_modelo(resposta, lido)
        try:
            passos = [p for p in lido["passos"] if _serve(p)]
            return RespostaDoModelo(str(lido["situacao"]), passos, bool(lido["demonstracao"]))
        except (KeyError, TypeError) as e:
            raise _fora() from e

    def _recusa_do_modelo(self, resposta: httpx.Response, lido: dict[str, Any]) -> Parou:
        motivo = str(lido.get("motivo", ""))
        LOG.warning("a entrada respondeu %d (%s) a uma pergunta", resposta.status_code, limpo(motivo, 40))
        if "X-Prova" in resposta.headers:  # o recusado foi este programa, e não a pessoa
            return _fora()
        try:
            self._confere_a_vez(resposta, lido)
        except Parou as e:
            return e
        if resposta.status_code == 403 and motivo in BLOQUEIOS:
            return Parou(motivo, limpo(lido.get("detail", "")))
        if motivo.startswith("modelo_"):
            return Parou("modelo_sem_resposta", "O modelo não respondeu, tente de novo.")
        return _fora()

    @staticmethod
    def _confere_a_vez(resposta: httpx.Response, lido: dict[str, Any]) -> None:
        """Quem a entrada barra antes de tudo: crachá vencido e chamadas demais."""
        if resposta.status_code == 401:
            raise Parou("login_vencido", "O seu login venceu. Entre de novo.")
        if resposta.status_code == 429 and lido.get("motivo") == "teto_do_dia":
            volta = limpo(lido.get("volta_em", ""), 40)
            raise Parou("teto_do_dia", f"O limite do dia acabou.{_quando(volta)}", volta or None)
        if resposta.status_code == 429:
            raise Parou("frequencia", "Chamadas demais em um minuto. Tente de novo daqui a pouco.")

    async def _manda(
        self, caminho: str, cracha: str, corpo: bytes, cabecalhos: dict[str, str], espera: float
    ) -> httpx.Response:
        todos = {"Authorization": f"Bearer {cracha}", "Content-Type": "application/json", **cabecalhos}
        try:
            async with asyncio.timeout(espera):  # o do httpx recomeça a cada pedaço que chega
                return await self._rede.post(self._endereco + caminho, content=corpo, headers=todos)
        except (TimeoutError, httpx.HTTPError) as e:
            LOG.warning("a entrada não respondeu a %s: %s", caminho, type(e).__name__)
            raise SemResposta from e


def _serve(passo: Any) -> bool:
    """O que a entrada aceita de volta. Um passo de outro tipo faria toda a conversa ser recusada depois."""
    if not isinstance(passo, dict):
        return False
    if passo.get("type") == "model_output":
        conteudo = passo.get("content")
        return isinstance(conteudo, list) and all(isinstance(c, dict) and c.get("type") == "text" for c in conteudo)
    return passo.get("type") in ("thought", "function_call")


def _quando(volta_em: str) -> str:
    try:
        return datetime.fromisoformat(volta_em).strftime(" Volta em %d/%m, às %H:%M.")
    except ValueError:
        return ""
