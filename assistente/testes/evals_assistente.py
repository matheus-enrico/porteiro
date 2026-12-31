"""A medição do assistente, com o projeto inteiro no ar. O nome não começa por test_: só roda quando alguém manda."""

import asyncio
import os
import subprocess
from pathlib import Path

import httpx

from testes.avaliador.mede import DEMONSTRACAO, Medicao, escreve
from testes.avaliador.porteiro import NaoMediu, Porteiro

ROTEIROS = Path(__file__).parents[2] / "roteiros"


def _cracha(pessoa: str, cliente: str) -> str:
    feito = subprocess.run([ROTEIROS / "_cracha.sh", pessoa, cliente], capture_output=True, text=True, timeout=90)
    if feito.returncode != 0:
        raise NaoMediu(f"{pessoa} não conseguiu entrar pelo {cliente}")
    return feito.stdout.strip()


def _exige(nome: str) -> str:
    if not os.environ.get(nome):
        raise NaoMediu(f'falta {nome}. Quem mede com o Gemini é "esteira evals"; sem chave, provas/avaliador.sh.')
    return os.environ[nome]


def test_mede_o_assistente() -> None:
    """Falha só se a medição não valer. Quem reprova um caso é o mínimo dele, no resultado."""
    enderecos = {parte: _exige(f"URL_{parte.upper()}") for parte in ("assistente", "central", "entrada")}
    modelo, saida = _exige("EVALS_MODELO"), Path(_exige("EVALS_SAIDA"))
    # O limite do plano grátis muda por modelo e por conta: veja o seu em https://aistudio.google.com/rate-limit.
    por_minuto = int(os.environ.get("EVALS_PERGUNTAS_POR_MINUTO") or (10_000 if modelo == DEMONSTRACAO else 10))

    async def tudo() -> None:
        async with httpx.AsyncClient(trust_env=False) as rede:
            medicao = Medicao(Porteiro(rede, enderecos, _cracha), modelo, por_minuto)
            escreve(await medicao.mede(int(_exige("EVALS_RODADAS"))), modelo, saida)

    asyncio.run(tudo())
