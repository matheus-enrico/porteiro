"""As chaves públicas com que o Keycloak assina os crachás."""

import asyncio

import httpx
import jwt

ESPERA = 3.0


class Keycloak:
    def __init__(self, rede: httpx.AsyncClient, endereco: str) -> None:
        self._rede = rede
        self._certos = f"{endereco}/protocol/openid-connect/certs"

    async def chaves(self) -> dict[str, jwt.PyJWK] | None:
        """Pelo nome (kid), ou None se ele não respondeu direito."""
        try:
            async with asyncio.timeout(ESPERA):
                resposta = await self._rede.get(self._certos)
            conjunto = jwt.PyJWKSet.from_dict(resposta.raise_for_status().json())
        except TimeoutError, httpx.HTTPError, jwt.PyJWTError, ValueError, AttributeError:
            return None
        return {c.key_id: c for c in conjunto.keys if c.key_id}
