"""Fala com a entrada de verdade. Só roda com o projeto inteiro no ar, por scripts/contrato.sh."""

import asyncio
import os
import subprocess
import uuid
from pathlib import Path

import httpx
import pytest

from app.dados.assinatura import Assinatura
from app.dados.entrada import Entrada
from app.modelos.conversa import Parou

ROTEIROS = Path(__file__).parents[2] / "roteiros"


def _cracha(pessoa: str) -> str:
    # O login inteiro, com PKCE: é a mesma peça dos roteiros.
    feito = subprocess.run([ROTEIROS / "_cracha.sh", pessoa, "assistente"], capture_output=True, text=True, check=True)
    return feito.stdout.strip()


def test_as_ferramentas_se_leem_e_o_modelo_so_atende_quem_ele_conhece() -> None:
    cracha = _cracha("bruno")

    async def conversa() -> None:
        async with httpx.AsyncClient(trust_env=False) as rede:
            entrada = Entrada(rede, os.environ["URL_ENTRADA"], Assinatura())
            ferramentas = {f.nome: f for f in await entrada.ferramentas(cracha)}
            assert set(ferramentas) == {"consultar_pedido", "reembolsar_pedido", "ver_solicitacao"}
            assert [n for n, f in ferramentas.items() if f.pede_id] == ["reembolsar_pedido"]
            veio = await entrada.chama(cracha, "consultar_pedido", {"pedido": 120})
            assert (veio.resultado, (veio.dados or {})["valor"]) == ("concluído", "480.00")
            negado = await entrada.chama(cracha, "ver_solicitacao", {"solicitacao": str(uuid.uuid4())})
            assert (negado.resultado, bool(negado.mensagem)) == ("negado", True)
            # A chave deste teste a entrada não conhece: só a do assistente que está no ar.
            with pytest.raises(Parou, match="sistema_fora"):
                await entrada.pergunta(cracha, b"{}", 10)

    asyncio.run(conversa())


def test_o_assistente_no_ar_conversa_pela_entrada() -> None:
    cabecalhos = {"Authorization": f"Bearer {_cracha('ana')}"}
    nova = {"id": str(uuid.uuid4()), "texto": "consulte o pedido 120"}
    url = os.environ["URL_ASSISTENTE"] + "/conversa/mensagens"
    lida = httpx.post(url, json=nova, headers=cabecalhos, timeout=30, trust_env=False).json()
    assert lida["demonstracao"] is True
    assert lida["mensagem"]["feito"][0]["dados"]["situacao"] == "entregue"
    assert "480,00" in lida["mensagem"]["resposta"]
