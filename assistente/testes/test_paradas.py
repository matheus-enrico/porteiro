"""Quando a mensagem não vai até o fim: o que foi feito continua na tela, e a pessoa lê por quê."""

import asyncio
import time
import uuid
from typing import Any

import httpx

from testes.imitacoes import CONSULTAR, REEMBOLSAR, VER, Cena, devolve, diz, modelo, recusa, reembolso, roda, usa

PERDIDA = httpx.ReadTimeout("a resposta se perdeu")
FALHOU = devolve("falhou", "Sistema fora do ar.")
FEITO = devolve("concluído", "Reembolso feito.")


@roda
async def test_reembolso_sem_resposta_repete_uma_vez_com_o_mesmo_id(c: Cena) -> None:
    for primeira in (PERDIDA, FALHOU, httpx.Response(503, json={})):
        c.porteiro.chamadas.clear()
        c.porteiro.das_ferramentas = [primeira, FEITO]
        c.porteiro.do_modelo = [modelo(reembolso()), modelo(diz("Feito."))]
        m = await c.mensagem("reembolse")
        assert [a["resultado"] for a in m["feito"]] == ["concluído"]
        ids = c.porteiro.ids()
        assert len(ids) == 2
        assert ids[0] == ids[1]


@roda
async def test_continuou_sem_resposta_para_ali_e_nunca_paga_duas_vezes(c: Cena) -> None:
    # Negado na repetição também não esclarece: quem foi bloqueado é negado sem ninguém olhar o pagamento.
    for segunda in (PERDIDA, FALHOU, devolve("negado", "bloqueado"), recusa(429, "frequencia"), recusa(401, "")):
        c.porteiro.chamadas.clear()
        c.porteiro.perguntas.clear()
        c.porteiro.das_ferramentas = [PERDIDA, segunda]
        c.porteiro.do_modelo = [modelo(reembolso("a"), reembolso("b", valor=70)), modelo(diz("Paguei!"))]
        m = await c.mensagem("reembolse")
        assert [a["resultado"] for a in m["feito"]] == ["sem_resposta"]
        assert m["feito"][0]["mensagem"] == "sem resposta: ainda não se sabe se foi pago"
        assert (m["resposta"], m["aviso"]["tipo"]) == (None, "sem_resposta")
        assert len(c.porteiro.perguntas) == 1  # não consultou o modelo de novo
        assert len(c.porteiro.chamadas) == 2  # nem fez o que vinha depois

    # Outra mensagem, até depois de começar de novo, usa o mesmo id. Uma recusa no meio não muda isso.
    perdido = c.porteiro.ids()[0]
    assert await c.limpa() == 204
    for resposta in (devolve("negado", "bloqueado"), recusa(429, "frequencia"), FEITO, FEITO):
        c.porteiro.das_ferramentas = [resposta]
        c.porteiro.do_modelo = [modelo(reembolso(valor="50.00")), modelo(diz("Feito."))]
        await c.mensagem("tente de novo")
    ids = c.porteiro.ids()[2:]
    assert ids[:3] == [perdido] * 3
    assert ids[3] != perdido  # já se soube: agora é outro reembolso


@roda
async def test_a_mensagem_que_esclarece_o_perdido_nao_paga_outra_vez(c: Cena) -> None:
    c.porteiro.das_ferramentas = [PERDIDA, PERDIDA, FEITO]
    c.porteiro.do_modelo = [modelo(reembolso())]
    assert (await c.mensagem("reembolse"))["aviso"]["tipo"] == "sem_resposta"
    perdido = c.porteiro.ids()[0]
    c.porteiro.chamadas.clear()
    # O modelo pede o mesmo reembolso duas vezes na mesma mensagem.
    c.porteiro.do_modelo = [modelo(reembolso("a")), modelo(reembolso("b")), modelo(diz("Feito."))]
    numero = str(uuid.uuid4())
    m = await c.mensagem("tente de novo", numero=numero)
    assert c.porteiro.ids() == [perdido] * 2
    assert [a["resultado"] for a in m["feito"]] == ["concluído"]
    # A mesma mensagem, reenviada quando a conversa já foi esquecida, ainda é a mesma.
    assert await c.limpa() == 204
    c.porteiro.do_modelo = [modelo(reembolso()), modelo(diz("Feito."))]
    await c.mensagem("tente de novo", numero=numero)
    assert c.porteiro.ids() == [perdido] * 3
    # Outra mensagem é outro reembolso.
    c.porteiro.do_modelo = [modelo(reembolso()), modelo(diz("Feito."))]
    await c.mensagem("reembolse mais uma vez")
    assert c.porteiro.ids()[3] != perdido


@roda
async def test_sem_nada_perdido_a_repeticao_usa_o_mesmo_id(c: Cena) -> None:
    c.porteiro.do_modelo = [modelo(reembolso("a")), modelo(reembolso("b")), modelo(diz("Feito."))]
    await c.mensagem("reembolse")
    assert len(c.porteiro.ids()) == 2
    assert len(set(c.porteiro.ids())) == 1


@roda
async def test_o_reembolso_sem_resposta_e_so_da_pessoa(c: Cena) -> None:
    c.porteiro.das_ferramentas = [PERDIDA]
    c.porteiro.do_modelo = [modelo(reembolso())]
    await c.mensagem("reembolse")
    await c.mensagem("reembolse", "marta")
    assert len(set(c.porteiro.ids())) == 2


@roda
async def test_bloqueada_antes_de_tudo_a_mensagem_e_recusada(c: Cena) -> None:
    await c.mensagem("olá")
    for motivo in ("pessoa_bloqueada", "ia_bloqueada", "ferramenta_bloqueada"):
        c.porteiro.ferramentas = []
        c.porteiro.do_modelo = [recusa(403, motivo, "Está bloqueado pela segurança.")]
        r = await c.manda("reembolse")
        assert (r.status_code, r.json()["motivo"]) == (403, motivo)
        assert r.json()["detail"] == "Está bloqueado pela segurança."
    # Desbloqueada, o que já tinha sido dito continua lá, e a recusada não ficou.
    c.porteiro.ferramentas = [CONSULTAR, REEMBOLSAR, VER]
    assert [m["texto"] for m in (await c.conversa())["mensagens"]] == ["olá"]
    c.porteiro.do_modelo = [modelo(diz("Oi!"))]
    await c.mensagem("reembolse")


@roda
async def test_parou_no_meio_mostra_o_que_ja_foi_feito_e_o_motivo(c: Cena) -> None:
    casos: list[tuple[httpx.Response | Exception, str, str]] = [
        (recusa(403, "pessoa_bloqueada", "Você está bloqueado pela segurança."), "pessoa_bloqueada", "bloqueado"),
        (recusa(429, "teto_do_dia", volta_em="2027-01-01T00:00:00Z"), "teto_do_dia", "Volta em 01/01, às 00:00"),
        (recusa(429, "teto_do_dia", volta_em="?"), "teto_do_dia", "O limite do dia acabou."),
        (recusa(429, "frequencia"), "frequencia", "um minuto"),
        (recusa(401, ""), "login_vencido", "Entre de novo"),
        (recusa(503, "modelo_ocupado"), "modelo_sem_resposta", "O modelo não respondeu, tente de novo."),
        (recusa(502, "modelo_recusou"), "modelo_sem_resposta", "O modelo não respondeu, tente de novo."),
        (PERDIDA, "modelo_sem_resposta", "O modelo não respondeu, tente de novo."),
        (recusa(503, "central_sem_resposta"), "sistema_fora", "fora do ar"),
        (httpx.Response(200, json={"passos": 1}), "sistema_fora", "fora do ar"),
        (httpx.Response(200, text="<html>"), "sistema_fora", "fora do ar"),
        (httpx.Response(403, headers={"X-Prova": "recusada"}, json={"motivo": "sem_permissao"}), "sistema_fora", ""),
        (modelo(diz("Paguei e"), situacao="incomplete"), "nao_terminou", "pela metade"),
        (modelo(), "nao_terminou", "não disse nada"),
    ]
    for parada, tipo, texto in casos:
        c.porteiro.do_modelo = [modelo(reembolso()), parada, modelo(diz("Não devia chegar aqui."))]
        m = await c.mensagem("reembolse")
        assert len(m["feito"]) == 1, tipo
        assert m["aviso"]["tipo"] == tipo
        assert texto in m["aviso"]["texto"]
        assert m["respondendo"] is False
    assert (await c.conversa())["mensagens"][1]["aviso"]["volta_em"] == "2027-01-01T00:00:00Z"
    # Depois de tudo isso, a conversa segue.
    assert (await c.mensagem("e agora?"))["resposta"] == "Não devia chegar aqui."


@roda
async def test_as_regras_mudam_no_meio_a_consulta_seguinte_e_negada_e_o_modelo_nao_e_mais_chamado(c: Cena) -> None:
    nao_pode = "Sua equipe não pode usar o assistente."
    consulta = [modelo(usa("consultar_pedido", f"c{n}", pedido=n)) for n in (120, 121)]
    c.porteiro.das_ferramentas = [
        devolve("concluído", "Pedido encontrado."),
        devolve("negado", "A equipe suporte não pode consultar pedidos pelo assistente."),
    ]
    c.porteiro.do_modelo = [*consulta, recusa(403, "sem_permissao", nao_pode), modelo(diz("Não devia chegar aqui."))]
    m = await c.mensagem("consulte os pedidos 120 e 121", "ana")
    assert [a["resultado"] for a in m["feito"]] == ["concluído", "negado"]
    assert (m["resposta"], m["aviso"]) == (None, {"tipo": "sem_permissao", "texto": nao_pode, "volta_em": None})
    assert len(c.porteiro.perguntas) == 3  # a terceira é a que a central recusou, e não houve outra
    # O que foi feito continua na conversa enquanto a Ana puder fazer mais alguma coisa por aqui.
    assert (await c.conversa("ana"))["mensagens"] == [m]


@roda
async def test_sem_a_tela_do_assistente_a_mensagem_seguinte_e_recusada_sem_nada_feito(c: Cena) -> None:
    await c.mensagem("olá", "ana")
    # A equipe ainda consulta pelas outras IAs, mas por aqui a central já não oferece nada.
    c.porteiro.ferramentas = []
    c.porteiro.do_modelo = [recusa(403, "sem_permissao", "Sua equipe não pode usar o assistente.")]
    r = await c.manda("consulte o pedido 120", "ana")
    assert (r.status_code, r.json()["motivo"]) == (403, "sem_permissao")
    assert r.json()["detail"] == "Sua equipe não pode usar o assistente."
    assert c.porteiro.chamadas == []
    # As regras voltam: a conversa de antes ainda está lá, sem a mensagem recusada.
    c.porteiro.ferramentas = [CONSULTAR]
    assert [m["texto"] for m in (await c.conversa("ana"))["mensagens"]] == ["olá"]


@roda
async def test_no_maximo_seis_perguntas(c: Cena) -> None:
    c.porteiro.do_modelo = [lambda _: modelo(reembolso(valor=len(c.porteiro.perguntas)))]
    m = await c.mensagem("reembolse sem parar")
    assert len(c.porteiro.perguntas) == 6
    assert len(m["feito"]) == 5
    assert m["aviso"]["tipo"] == "nao_terminou"


@roda
async def test_no_maximo_60_segundos(c: Cena) -> None:
    def demora(segundos: float, resposta: httpx.Response) -> Any:
        def responde(_: dict[str, Any]) -> httpx.Response:
            c.relogio.agora += segundos
            return resposta

        return responde

    c.porteiro.do_modelo = [modelo(reembolso()), demora(61, modelo(reembolso(valor=70)))]
    m = await c.mensagem("reembolse")
    assert ([a["valor"] for a in m["feito"]], m["aviso"]["tipo"]) == (["50.00"], "nao_terminou")
    # Não começa um reembolso sem tempo para saber no que deu.
    c.porteiro.do_modelo = [demora(50, modelo(reembolso(valor=80))), modelo(diz("Feito."))]
    m = await c.mensagem("reembolse")
    assert (m["feito"], m["aviso"]["tipo"]) == ([], "nao_terminou")
    assert [x["arguments"]["valor"] for x in c.porteiro.chamadas] == [50]


@roda
async def test_consulta_presa_no_fim_nao_passa_dos_60_segundos(c: Cena) -> None:
    def quase_no_fim(_: dict[str, Any]) -> httpx.Response:
        c.relogio.agora += 59.5
        return modelo(usa("consultar_pedido", pedido=120))

    async def presa(_: dict[str, Any]) -> httpx.Response:
        await asyncio.sleep(30)
        return FEITO

    c.porteiro.do_modelo, c.porteiro.das_ferramentas = [quase_no_fim], [presa]
    inicio = time.monotonic()
    m = await c.mensagem("consulte")
    assert time.monotonic() - inicio < 3  # restava meio segundo, e a espera de sempre é de 6
    assert ([a["resultado"] for a in m["feito"]], m["aviso"]["tipo"]) == (["falhou"], "nao_terminou")


@roda
async def test_ferramenta_ou_lista_que_falha(c: Cena) -> None:
    consulta = {"type": "function_call", "id": "c1", "name": "consultar_pedido", "arguments": {"pedido": 120}}
    invalida = httpx.Response(400, json={"detail": "x"})
    do_protocolo = httpx.Response(200, json={"error": {"code": -32602}})
    casos: list[tuple[httpx.Response | Exception, str]] = [
        (PERDIDA, "falhou"),
        (httpx.Response(200, json={"result": {}}), "falhou"),
        (invalida, "negado"),
    ]
    for resposta, resultado in [*casos, (do_protocolo, "negado")]:
        c.porteiro.das_ferramentas = [resposta]
        c.porteiro.do_modelo = [modelo(consulta), modelo(diz("Não consegui."))]
        m = await c.mensagem("consulte")
        assert [a["resultado"] for a in m["feito"]] == [resultado]
        assert m["resposta"] == "Não consegui."
    for lista, codigo in [
        (httpx.Response(503, json={}), 503),
        (recusa(429, "frequencia"), 429),
        (recusa(401, ""), 401),
    ]:
        c.porteiro.lista = lista
        assert (await c.rede.get("/conversa", headers=c.de("ana"))).status_code == codigo
    c.porteiro.lista = httpx.Response(503, json={})
    assert (await c.mensagem("consulte"))["aviso"]["tipo"] == "sistema_fora"


@roda
async def test_o_que_o_modelo_inventa_nao_derruba_a_conversa(c: Cena) -> None:
    estranhos = [
        {"type": "function_call", "id": "a", "name": "reembolsar_pedido", "arguments": "tudo"},
        {"type": "function_call", "id": "b", "name": "reembolsar_pedido"},
        reembolso("c", pedido={"x": "\ud83d"}, valor="NaN"),
        reembolso("d", pedido="muito", valor="1e999999999"),
        {"type": "google_search_call", "x": 1},
        {"type": "model_output", "content": [{"type": "image", "uri": "https://x.example"}]},
    ]
    c.porteiro.das_ferramentas = [devolve("negado", "número inválido")]
    meio_emoji = httpx.Response(
        200,
        content=b'{"situacao":"completed","demonstracao":true,"passos":[{"type":"model_output","content":'
        b'[{"type":"text","text":"oi \\ud83d"}]}]}',
    )
    c.porteiro.do_modelo = [modelo(*estranhos), meio_emoji]
    m = await c.mensagem("reembolse")
    assert m["resposta"] == "oi ?"
    assert {a["resultado"] for a in m["feito"]} == {"negado"}
    tipos = {p["type"] for p in c.porteiro.perguntas[-1]["conversa"]}
    assert tipos == {"user_input", "function_call", "function_result"}
    assert (await c.mensagem("e agora?"))["resposta"] == "oi ?"


@roda
async def test_vinte_pessoas_ao_mesmo_tempo_nao_esperam_umas_pelas_outras(c: Cena) -> None:
    todas = asyncio.Barrier(20)

    async def junta(_: dict[str, Any]) -> httpx.Response:
        await todas.wait()  # só passa quando as 20 estiverem aqui
        return modelo(diz("Oi!"))

    c.porteiro.do_modelo = [junta]
    async with asyncio.timeout(10):
        respostas = await asyncio.gather(*(c.mensagem("olá", f"pessoa{n}") for n in range(20)))
    assert {r["resposta"] for r in respostas} == {"Oi!"}
