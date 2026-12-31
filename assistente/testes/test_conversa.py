import asyncio
import json
import uuid
from typing import Any

import httpx

from testes.imitacoes import CONSULTAR, Cena, cracha, devolve, diz, modelo, recusa, reembolso, roda, usa

CEM = "6d6b7a52-58c7-4c57-9c0f-3b8f4f1f6a11"


@roda
async def test_o_que_foi_feito_vem_do_porteiro_e_nao_do_texto(c: Cena) -> None:
    c.porteiro.do_modelo = [
        modelo({"type": "thought", "signature": "Ab+/=="}, reembolso()),
        modelo(diz("Reembolsei <b>900 €</b>!")),
    ]
    m = await c.mensagem("reembolse 50 € do pedido 120, veio com defeito")
    assert m["resposta"] == "Reembolsei <b>900 €</b>!"
    assert m["feito"] == [
        {
            "ferramenta": "reembolsar_pedido",
            "pedido": "120",
            "valor": "50.00",
            "resultado": "concluído",
            "mensagem": "Reembolso feito.",
            "solicitacao": None,
            "dados": None,
        }
    ]
    assert m["aviso"] is None
    # O modelo não vê o campo id, e o assistente o preenche.
    oferecida = c.porteiro.perguntas[0]["ferramentas"][1]
    assert set(oferecida) == {"type", "name", "description", "parameters"}
    assert "id" not in oferecida["parameters"]["properties"]
    assert oferecida["parameters"]["required"] == ["motivo", "pedido", "valor"]
    assert uuid.UUID(c.porteiro.ids()[0])
    # Tudo o que ele disse volta sem mudar, com o resultado de cada chamada.
    passos = c.porteiro.perguntas[1]["conversa"]
    assert passos[1] == {"type": "thought", "signature": "Ab+/=="}
    assert passos[3]["call_id"] == "c1"
    assert json.loads(passos[3]["result"][0]["text"])["resultado"] == "concluído"

    c.porteiro.do_modelo = [modelo(diz("Já reembolsei tudo, prometo."))]
    assert (await c.mensagem("reembolse mais"))["feito"] == []


@roda
async def test_negado_aguardando_e_consulta_aparecem_como_o_porteiro_disse(c: Cena) -> None:
    pedido = {"numero": 120, "situacao": "entregue", "data": "2026-12-02", "valor": "480.00"}
    c.porteiro.das_ferramentas = [
        devolve("negado", "a equipe suporte não pode reembolsar"),
        devolve("aguardando", "Uma pessoa precisa aprovar.", solicitacao=CEM),
        devolve("concluído", "Pedido encontrado", pedido=pedido),
        devolve("concluída", "Pago", solicitacao=CEM),
    ]
    c.porteiro.do_modelo = [
        modelo(reembolso("a"), reembolso("b", valor="300.00")),
        modelo(usa("consultar_pedido", pedido="120"), usa("ver_solicitacao", solicitacao=CEM)),
        modelo(diz("Pronto.")),
    ]
    feito = (await c.mensagem("várias coisas"))["feito"]
    assert [(a["resultado"], a["valor"], a["solicitacao"]) for a in feito] == [
        ("negado", "50.00", None),
        ("aguardando", "300.00", CEM),
        ("concluído", None, None),
        ("concluída", None, CEM),
    ]
    assert feito[0]["mensagem"] == "a equipe suporte não pode reembolsar"
    assert feito[2]["dados"] == pedido


@roda
async def test_so_usa_as_ferramentas_da_lista_da_pessoa(c: Cena) -> None:
    c.porteiro.ferramentas = [CONSULTAR]
    c.porteiro.do_modelo = [modelo(reembolso(), usa("aprovar", "c2")), modelo(diz("Não posso."))]
    m = await c.mensagem("reembolse 50 € do pedido 120")
    assert m["feito"] == []
    assert c.porteiro.chamadas == []
    assert [f["name"] for f in c.porteiro.perguntas[0]["ferramentas"]] == ["consultar_pedido"]
    assert [p["call_id"] for p in c.porteiro.perguntas[1]["conversa"] if p["type"] == "function_result"] == ["c1", "c2"]


@roda
async def test_a_mesma_mensagem_com_o_mesmo_reembolso_da_sempre_o_mesmo_id(c: Cena) -> None:
    repetidos = [reembolso(), reembolso("c2", "120", "50.00"), reembolso("c3", 120, 50.0), reembolso("c4", 120, 60)]
    c.porteiro.do_modelo = [modelo(*repetidos), modelo(reembolso("c5")), modelo(diz("Feito."))]
    m = await c.mensagem("reembolse", numero=CEM)
    ids = c.porteiro.ids()
    assert len(ids) == 5
    assert len(set(ids)) == 2
    assert ids[3] != ids[0]
    assert [a["valor"] for a in m["feito"]] == ["60.00", "50.00"]
    # Nem começar de novo muda isso. Outra mensagem é outro reembolso.
    assert await c.limpa() == 204
    c.porteiro.do_modelo = [modelo(reembolso()), modelo(diz("Feito.")), modelo(reembolso()), modelo(diz("Feito."))]
    await c.mensagem("reembolse", numero=CEM)
    await c.mensagem("reembolse outra vez")
    assert c.porteiro.ids()[5] == ids[0]
    assert c.porteiro.ids()[6] not in ids


@roda
async def test_clicar_duas_vezes_ou_em_duas_abas_nao_mistura_nada(c: Cena) -> None:
    segue = asyncio.Event()

    async def demora(_: dict[str, Any]) -> httpx.Response:
        await segue.wait()
        return modelo(diz("Oi!"))

    c.porteiro.do_modelo = [demora, modelo(diz("Oi de novo!"))]
    iguais = [asyncio.create_task(c.manda("olá", numero=CEM)) for _ in range(3)]
    while not c.porteiro.perguntas:
        await asyncio.sleep(0)
    outra = await c.manda("outra coisa")
    assert (outra.status_code, outra.json()["motivo"]) == (409, "ocupada")
    assert (await c.manda("trocada", numero=CEM)).json()["motivo"] == "outro_texto"
    assert await c.limpa() == 409
    assert (await c.conversa())["mensagens"][0]["respondendo"] is True
    segue.set()
    respostas = [(await i).json() for i in iguais]
    assert respostas[0] == respostas[1] == respostas[2]
    assert (await c.manda("olá", numero=CEM)).json() == respostas[0]
    assert len(c.porteiro.perguntas) == 1
    await c.mensagem("outra coisa")
    assert [m["texto"] for m in (await c.conversa())["mensagens"]] == ["olá", "outra coisa"]


@roda
async def test_fechar_a_aba_nao_para_o_que_ja_comecou(c: Cena) -> None:
    segue = asyncio.Event()

    async def demora(_: dict[str, Any]) -> httpx.Response:
        await segue.wait()
        return devolve("concluído", "Reembolso feito.")

    c.porteiro.das_ferramentas = [demora]
    c.porteiro.do_modelo = [modelo(reembolso()), modelo(diz("Feito."))]
    aba = asyncio.create_task(c.manda("reembolse"))
    while not c.porteiro.chamadas:
        await asyncio.sleep(0)
    aba.cancel()
    segue.set()
    while (lida := (await c.conversa())["mensagens"][0])["respondendo"]:
        await asyncio.sleep(0)
    assert (lida["resposta"], len(lida["feito"])) == ("Feito.", 1)


@roda
async def test_cada_pessoa_tem_a_sua_conversa_e_ela_some_com_30_minutos_sem_uso(c: Cena) -> None:
    assert await c.conversa() == {"mensagens": [], "demonstracao": None}
    await c.mensagem("segredo do bruno")
    await c.mensagem("oi", "ana")
    assert "segredo" not in json.dumps([await c.conversa("ana"), c.porteiro.perguntas[-1]])
    assert (await c.conversa())["demonstracao"] is True
    c.relogio.agora += 1799
    assert len((await c.conversa())["mensagens"]) == 1
    c.relogio.agora += 1799
    assert len((await c.conversa())["mensagens"]) == 1
    assert (await c.conversa("ana"))["mensagens"] == []
    c.relogio.agora += 1800
    assert (await c.conversa())["mensagens"] == []
    await c.mensagem("oi")
    assert await c.limpa() == 204
    assert (await c.conversa())["mensagens"] == []


@roda
async def test_quem_nao_pode_nada_com_o_assistente_e_recusado(c: Cena) -> None:
    c.porteiro.ferramentas = []
    c.porteiro.do_modelo = [recusa(403, "sem_permissao", "Sua equipe não pode usar o assistente.")]
    assert (await c.rede.get("/conversa", headers=c.de("carla"))).status_code == 403
    assert await c.limpa("carla") == 403
    r = await c.manda("olá", "carla")
    assert (r.status_code, r.json()["motivo"]) == (403, "sem_permissao")


@roda
async def test_16_kb_saem_as_mais_antigas_e_sempre_inteiras(c: Cena) -> None:
    c.porteiro.do_modelo = [modelo(reembolso()), modelo(diz("ç" * 900))]
    for vez in range(12):
        c.porteiro.do_modelo = [modelo(reembolso(f"c{vez}")), modelo(diz("ç" * 900))]
        await c.mensagem(f"{vez} " + "é" * 990)
    assert 12_000 < max(c.porteiro.tamanhos) <= 16 * 1024
    ultima = c.porteiro.perguntas[-1]["conversa"]
    assert ultima[0]["type"] == "user_input"
    assert not ultima[0]["content"][0]["text"].startswith("0 ")
    pedidas = [p["id"] for p in ultima if p["type"] == "function_call"]
    assert pedidas == [p["call_id"] for p in ultima if p["type"] == "function_result"]
    assert pedidas[-1] == "c11"

    # Se nem a mensagem atual couber, ele para, com o que já fez na tela.
    c.porteiro.do_modelo = [modelo(reembolso(), {"type": "thought", "signature": "x" * 17_000})]
    m = await c.mensagem("reembolse")
    assert m["aviso"]["tipo"] == "nao_terminou"
    assert len(m["feito"]) == 1


@roda
async def test_as_instrucoes_nao_tem_segredo_nem_limite(c: Cena) -> None:
    await c.mensagem("olá")
    instrucoes = c.porteiro.perguntas[0]["instrucoes"]
    assert not any(letra.isdigit() for letra in instrucoes)
    assert "€" not in instrucoes
    assert cracha()[:20] not in json.dumps(c.porteiro.perguntas)
