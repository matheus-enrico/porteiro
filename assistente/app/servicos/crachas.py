"""Confere o crachá: só o que o Keycloak emitiu para o assistente, e que ainda vale."""

import asyncio
import time
from collections.abc import Callable
from dataclasses import dataclass

import jwt

from app.dados.keycloak import Keycloak
from app.modelos.conversa import Parou

GUARDA = 300.0
# Com o Keycloak parado, quem já entrou termina de usar o crachá, que vale 5 minutos.
GUARDA_SEM_KEYCLOAK = 660.0
JANELA = 30.0
BUSCAS_POR_JANELA = 2


@dataclass(frozen=True)
class Pessoa:
    nome: str
    cracha: str


def _invalido() -> Parou:
    return Parou("cracha_invalido", "O crachá falta ou não vale. Entre de novo.")


class Crachas:
    def __init__(
        self, keycloak: Keycloak, emissor: str, destinos: list[str], relogio: Callable[[], float] = time.monotonic
    ) -> None:
        self._keycloak = keycloak
        self._emissor = emissor
        self._destinos = destinos
        self._relogio = relogio
        self._chaves: dict[str, jwt.PyJWK] = {}
        self._em = float("-inf")
        self._buscas: list[float] = []
        self._trava = asyncio.Lock()

    async def confere(self, cracha: str) -> Pessoa:
        try:
            nome = jwt.get_unverified_header(cracha).get("kid")
        except jwt.PyJWTError as e:
            raise _invalido() from e
        chave = await self._chave(str(nome))
        try:
            dados = jwt.decode(
                cracha,
                chave,
                algorithms=["RS256"],
                issuer=self._emissor,
                audience=self._destinos,
                options={"require": ["exp", "iss", "aud", "azp", "preferred_username"]},
            )
        except jwt.PyJWTError as e:
            raise _invalido() from e
        if dados["azp"] != "assistente":
            raise Parou("outra_ia", "Este crachá não foi emitido para o assistente.")
        if not isinstance(dados["preferred_username"], str) or not dados["preferred_username"]:
            raise _invalido()
        return Pessoa(dados["preferred_username"], cracha)

    async def _chave(self, nome: str) -> jwt.PyJWK:
        if nome not in self._chaves or self._idade() >= GUARDA:
            async with self._trava:
                if nome not in self._chaves or self._idade() >= GUARDA:  # outra pode ter buscado enquanto esta esperava
                    await self._busca()
        if self._idade() >= GUARDA_SEM_KEYCLOAK:
            raise Parou("login_fora", "Login fora do ar. Tente de novo daqui a pouco.")
        if nome not in self._chaves:
            raise _invalido()
        return self._chaves[nome]

    def _idade(self) -> float:
        return self._relogio() - self._em

    async def _busca(self) -> None:
        """Poucas vezes: senão, cada crachá inventado viraria um pedido ao Keycloak."""
        agora = self._relogio()
        self._buscas = [b for b in self._buscas if agora - b < JANELA]
        sem_nenhuma = self._idade() >= GUARDA_SEM_KEYCLOAK
        # Sem chave nenhuma ninguém entra: aí vale tentar a cada segundo.
        if len(self._buscas) >= BUSCAS_POR_JANELA and not (sem_nenhuma and agora - self._buscas[-1] >= 1):
            return
        novas = await self._keycloak.chaves()
        self._buscas.append(self._relogio())
        if novas is not None:
            self._chaves, self._em = novas, self._relogio()
