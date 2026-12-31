"""Usa as ferramentas e anota o que o Porteiro respondeu. Um reembolso sem resposta nunca vira dois."""

import asyncio
import json
import uuid
from decimal import Decimal, InvalidOperation
from typing import Any

from app.dados.entrada import ESPERA_DA_FERRAMENTA, Entrada, limpo
from app.modelos.conversa import Acao, Mensagem, Parou
from app.modelos.porteiro import ID, Devolvida, Ferramenta, SemResposta
from app.servicos.crachas import Pessoa
from app.servicos.pergunta import naoterminou

SEM_RESPOSTA = "sem resposta: ainda não se sabe se foi pago"
NAO_SEI = ("falhou", "negado")
# Só vale como nome para o uuid5: o mesmo texto dá sempre o mesmo id.
ESPACO = uuid.UUID("5b1d7c1e-0f5e-4c39-9d5c-0a6f3f0b8a11")

Chave = tuple[str, str, str]


def _numero(valor: Any) -> str:
    """50, "50" e "50.00" são o mesmo valor."""
    try:
        lido = Decimal(str(valor).strip())
        inteiro = lido.quantize(Decimal("0.01"))
    except InvalidOperation, ValueError:
        return limpo(valor, 60)
    return str(inteiro if inteiro == lido else lido)


def _pedido(numero: Any) -> str:
    try:
        return str(int(str(numero).strip()))
    except ValueError:
        return limpo(numero, 60)


class Acoes:
    def __init__(self, entrada: Entrada, repete_em: float) -> None:
        self._entrada = entrada
        self._repete_em = repete_em
        # Reembolsos de que ainda não se sabe, por pessoa. "Começar de novo" não os apaga.
        self._sem_resposta: dict[tuple[str, Chave], str] = {}
        # O id que uma mensagem herdou de outra. Fica depois de esclarecido: pedir de novo nela é o mesmo reembolso.
        self._herdados: dict[tuple[str, str, Chave], str] = {}

    async def faz(
        self, pessoa: Pessoa, mensagem: Mensagem, ferramenta: Ferramenta, argumentos: dict[str, Any], resta: float
    ) -> str:
        """Devolve o que o modelo vai ler. Parou quer dizer que não se pergunta mais nada a ele."""
        if ferramenta.pede_id:
            return await self._faz_uma_vez(pessoa, mensagem, ferramenta, argumentos, resta)
        try:
            veio = await self._entrada.chama(pessoa.cracha, ferramenta.nome, argumentos, resta)
        except SemResposta:
            fora = "Sistema fora do ar. Tente de novo daqui a pouco."
            veio = Devolvida("falhou", fora, fora)
        mensagem.anota(self._acao(ferramenta, argumentos, veio))
        return veio.texto

    async def _faz_uma_vez(
        self, pessoa: Pessoa, mensagem: Mensagem, ferramenta: Ferramenta, argumentos: dict[str, Any], resta: float
    ) -> str:
        if resta < 2 * ESPERA_DA_FERRAMENTA + self._repete_em:
            raise naoterminou("faltou tempo para mais uma ação")  # começada agora, não daria para saber no que deu
        chave = self._chave(ferramenta, argumentos)
        lembrado = (pessoa.nome, chave)
        ja_havia = lembrado in self._sem_resposta
        # Guardado antes de mandar: se algo cair no meio, o próximo pedido igual ainda usa este id.
        novo = str(uuid.uuid5(ESPACO, json.dumps([mensagem.id, *chave])))
        nesta = (pessoa.nome, mensagem.id, chave)
        numero = self._sem_resposta.setdefault(lembrado, self._herdados.get(nesta, novo))
        if numero != novo:
            self._herdados[nesta] = numero
        try:
            veio = await self._insiste(pessoa.cracha, ferramenta.nome, {**argumentos, ID: numero})
        except Parou:
            if not ja_havia:
                del self._sem_resposta[lembrado]
            raise
        if veio is None:
            sem = Devolvida("sem_resposta", SEM_RESPOSTA, SEM_RESPOSTA)
            mensagem.anota(self._acao(ferramenta, argumentos, sem, numero))
            raise Parou("sem_resposta", f"{SEM_RESPOSTA.capitalize()}. Pedir de novo não paga duas vezes.")
        # Um "negado" não esclarece o que ficou de antes: quem foi bloqueado é negado sem ninguém olhar o pagamento.
        if veio.resultado != "negado" or not ja_havia:
            del self._sem_resposta[lembrado]
        mensagem.anota(self._acao(ferramenta, argumentos, veio, numero))
        return veio.texto

    async def _insiste(self, cracha: str, nome: str, argumentos: dict[str, Any]) -> Devolvida | None:
        """None é ninguém saber, mesmo depois de repetir com o mesmo id."""
        try:
            veio = await self._entrada.chama(cracha, nome, argumentos)
            if veio.resultado != "falhou":
                return veio
        except SemResposta:
            pass  # pode ter sido feito: a repetição esclarece
        await asyncio.sleep(self._repete_em)
        try:
            veio = await self._entrada.chama(cracha, nome, argumentos)
        except SemResposta, Parou:
            return None
        return None if veio.resultado in NAO_SEI else veio

    @staticmethod
    def _chave(ferramenta: Ferramenta, argumentos: dict[str, Any]) -> Chave:
        if "pedido" in argumentos and "valor" in argumentos:
            return ferramenta.nome, _pedido(argumentos["pedido"]), _numero(argumentos["valor"])
        return ferramenta.nome, json.dumps(argumentos, sort_keys=True), ""

    @staticmethod
    def _acao(ferramenta: Ferramenta, argumentos: dict[str, Any], veio: Devolvida, numero: str | None = None) -> Acao:
        return Acao(
            ferramenta=ferramenta.nome,
            pedido=_pedido(argumentos["pedido"]) if "pedido" in argumentos else None,
            valor=_numero(argumentos["valor"]) if "valor" in argumentos else None,
            resultado=veio.resultado,
            mensagem=veio.mensagem,
            solicitacao=veio.solicitacao,
            dados=veio.dados,
            id=numero,
        )
