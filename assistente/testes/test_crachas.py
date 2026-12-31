import asyncio
import base64
import json
import logging
import time

import httpx
import jwt
import pytest

from app.main import cria
from app.servicos.conversas import Esperas
from testes.imitacoes import EMISSOR, ENTRADA, OUTRA_CHAVE, Cena, cracha, roda

ROTAS = [("GET", "/conversa"), ("POST", "/conversa/mensagens"), ("POST", "/conversa/limpar")]
MENSAGEM = {"id": "6d6b7a52-58c7-4c57-9c0f-3b8f4f1f6a11", "texto": "olá"}


def _sem_assinatura(dados: str) -> str:
    """Um crachá que diz não precisar de assinatura."""
    topo = base64.urlsafe_b64encode(b'{"alg":"none","typ":"JWT","kid":"k1"}').rstrip(b"=").decode()
    return f"{topo}.{dados}."


@roda
async def test_so_entra_com_o_cracha_emitido_para_o_assistente(c: Cena) -> None:
    so_a_ia = base64.urlsafe_b64encode(json.dumps({"azp": "assistente"}).encode()).rstrip(b"=").decode()
    casos = {
        "sem crachá": (None, 401),
        "qualquer coisa": ("abc", 401),
        "vencido": (cracha(exp=int(time.time()) - 1), 401),
        "sem prazo": (cracha(exp=None), 401),
        "assinado por outro": (cracha(chave=OUTRA_CHAVE), 401),
        "chave desconhecida": (cracha(kid="k2"), 401),
        "de outro emissor": (cracha(iss="http://outro.test"), 401),
        "para outro sistema": (cracha(aud="central-painel"), 401),
        "sem pessoa": (cracha(preferred_username=None), 401),
        "pessoa vazia": (cracha(preferred_username=""), 401),
        "sem assinatura": (_sem_assinatura(so_a_ia), 401),
        "certo em tudo, mas sem assinatura": (_sem_assinatura(cracha().split(".")[1]), 401),
        "do painel": (cracha(azp="painel"), 403),
        "de outra IA": (cracha(azp="claude-code"), 403),
    }
    for nome, (qual, codigo) in casos.items():
        cabecalhos = {"Authorization": f"Bearer {qual}"} if qual else {}
        for metodo, rota in ROTAS:
            r = await c.rede.request(metodo, rota, headers=cabecalhos, json=MENSAGEM if "mensagens" in rota else None)
            assert r.status_code == codigo, (nome, rota)
            assert ("WWW-Authenticate" in r.headers) == (codigo == 401)
    assert c.porteiro.perguntas == []
    # Os crachás com chave inventada não viraram um pedido cada um.
    assert c.porteiro.buscas_de_chaves <= 3
    aceito = cracha(aud=[f"{ENTRADA}/mcp", "x"])
    assert (await c.rede.get("/conversa", headers={"Authorization": f"Bearer {aceito}"})).status_code == 200


@roda
async def test_com_o_keycloak_parado_quem_ja_entrou_continua_por_um_tempo(c: Cena) -> None:
    c.porteiro.keycloak_fora = True
    assert (await c.manda("olá")).status_code == 503
    c.porteiro.keycloak_fora = False
    c.relogio.agora += 2
    await c.mensagem("olá")
    c.porteiro.keycloak_fora = True
    c.relogio.agora += 600
    await c.mensagem("olá")
    c.relogio.agora += 61
    assert (await c.manda("olá")).json()["motivo"] == "login_fora"


@roda
async def test_a_prova_e_curta_e_a_chave_privada_nao_sai(c: Cena) -> None:
    await c.mensagem("olá")
    chaves = (await c.rede.get("/interno/chaves")).json()["keys"]
    assert len(chaves) == 1
    assert "d" not in chaves[0]
    prova = c.porteiro.provas[0]
    assert jwt.get_unverified_header(prova)["kid"] == chaves[0]["kid"]
    dados = jwt.decode(prova, jwt.PyJWK(chaves[0]), algorithms=["ES384"], audience="entrada", issuer="assistente")
    assert 0 < dados["exp"] - time.time() <= 30


@roda
async def test_dado_errado_e_recusado_sem_ser_repetido(c: Cena) -> None:
    numero = MENSAGEM["id"]
    casos: list[tuple[str, bytes]] = [
        ("vazia", json.dumps({"id": numero, "texto": "  "}).encode()),
        ("longa", json.dumps({"id": numero, "texto": "segredo" * 200}).encode()),
        ("id", json.dumps({"id": "segredo", "texto": "olá"}).encode()),
        ("campo a mais", json.dumps({**MENSAGEM, "pessoa": "segredo"}).encode()),
        ("tipo errado", json.dumps({"id": numero, "texto": ["segredo"]}).encode()),
        ("meio emoji", b'{"id":"%s","texto":"segredo \\ud83d"}' % numero.encode()),
        ("não é JSON", b'{"texto": segredo'),
        ("nada", b""),
        ("lista", b"[]"),
    ]
    for nome, corpo in casos:
        r = await c.rede.post(
            "/conversa/mensagens", content=corpo, headers={**c.de("bruno"), "Content-Type": "application/json"}
        )
        assert r.status_code == 400, (nome, r.text)
        assert "segredo" not in r.text
    grande = await c.rede.post("/conversa/mensagens", json={"texto": "a" * 70_000}, headers=c.de("bruno"))
    assert grande.status_code == 413
    assert (await c.rede.get("/nada")).status_code == 404
    assert (await c.rede.get("/conversa/limpar")).status_code == 405
    assert (await c.rede.get("/openapi.json")).status_code == 404
    await c.mensagem("ç" * 1000)


def test_nao_sobe_sem_saber_onde_esta_a_entrada() -> None:
    async def sobe() -> None:
        app = cria({"KEYCLOAK_ISSUER": EMISSOR}, Esperas())
        async with app.router.lifespan_context(app):
            pass

    with pytest.raises(RuntimeError, match="falta URL_ENTRADA"):
        asyncio.run(sobe())


def test_a_conversa_nao_vai_para_o_log(caplog: pytest.LogCaptureFixture) -> None:
    async def conversa(c: Cena) -> None:
        c.porteiro.do_modelo = [httpx.Response(500, json={"detail": "segredo"})]
        await c.mensagem("segredo")

    with caplog.at_level(logging.DEBUG):
        roda(conversa)()
    assert "respondeu 500" in caplog.text
    assert "segredo" not in caplog.text
