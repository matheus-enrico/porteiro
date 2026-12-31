"""A prova de que quem chama é o assistente. A chave nasce com o programa e nunca sai dele."""

import json
import time
import uuid
from typing import Any

import jwt
from cryptography.hazmat.primitives.asymmetric import ec
from jwt.algorithms import ECAlgorithm

VALIDADE = 30  # segundos


class Assinatura:
    def __init__(self) -> None:
        self._chave = ec.generate_private_key(ec.SECP256R1())
        self._nome = str(uuid.uuid4())

    def prova(self) -> str:
        dados = {"iss": "assistente", "aud": "entrada", "exp": int(time.time()) + VALIDADE}
        return jwt.encode(dados, self._chave, algorithm="ES256", headers={"kid": self._nome})

    def publicas(self) -> dict[str, list[dict[str, Any]]]:
        publica = json.loads(ECAlgorithm.to_jwk(self._chave.public_key()))
        return {"keys": [{**publica, "kid": self._nome, "use": "sig", "alg": "ES256"}]}
