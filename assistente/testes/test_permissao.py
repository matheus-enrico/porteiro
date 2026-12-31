"""Quem não pode usar o assistente, ou deixou de poder, não lê, não limpa, não repete e não deixa nada na memória."""

import asyncio
import uuid
from typing import Any

import httpx

from testes.imitacoes import Cena, recusa, roda


@roda
async def test_bloqueado_nao_le_conversa_ja_iniciada(c: Cena) -> None:
    await c.mensagem("olá", "bruno")
    # Bruno foi bloqueado depois de iniciar a conversa (crachá ainda dentro dos 5 min).
    c.porteiro.ferramentas = []
    c.porteiro.do_modelo = [recusa(403, "pessoa_bloqueada", "Você está bloqueado pela segurança.")]

    leitura = await c.rede.get("/conversa", headers=c.de("bruno"))
    assert leitura.status_code == 403, f"bloqueado leu GET /conversa: {leitura.status_code} {leitura.text}"


@roda
async def test_bloqueado_nao_limpa_conversa_ja_iniciada(c: Cena) -> None:
    await c.mensagem("olá", "bruno")
    c.porteiro.ferramentas = []
    c.porteiro.do_modelo = [recusa(403, "pessoa_bloqueada", "Você está bloqueado pela segurança.")]

    limpar = await c.limpa("bruno")
    assert limpar == 403, f"bloqueado executou POST /conversa/limpar: {limpar}"


@roda
async def test_bloqueado_nao_repete_mensagem_antiga(c: Cena) -> None:
    numero = str(uuid.uuid4())
    await c.mensagem("olá", "bruno", numero)
    c.porteiro.ferramentas = []
    c.porteiro.do_modelo = [recusa(403, "pessoa_bloqueada", "Você está bloqueado pela segurança.")]

    repetida = await c.manda("olá", "bruno", numero)
    assert repetida.status_code == 403, f"bloqueado repetiu mensagem antiga: {repetida.status_code} {repetida.text}"


@roda
async def test_sem_permissao_nao_le_conversa_durante_corrida(c: Cena) -> None:
    c.porteiro.ferramentas = []
    segue = asyncio.Event()

    async def demora(_: dict[str, Any]) -> httpx.Response:
        await segue.wait()
        return recusa(403, "sem_permissao", "Sua equipe não pode usar o assistente.")

    c.porteiro.do_modelo = [demora]
    envio = asyncio.create_task(c.manda("olá", "carla"))
    while not c.porteiro.perguntas:
        await asyncio.sleep(0)
    leitura = await c.rede.get("/conversa", headers=c.de("carla"))
    segue.set()
    await envio
    assert leitura.status_code == 403, (
        f"sem permissão leu GET /conversa na corrida: {leitura.status_code} {leitura.text}"
    )


@roda
async def test_sem_permissao_nao_cria_conversa_com_429_de_frequencia(c: Cena) -> None:
    # Carla (auditoria, sem permissão) força 429 na entrada, que barra antes de chegar à central.
    c.porteiro.ferramentas = []
    c.porteiro.lista = recusa(429, "frequencia", "Espere 60 segundos e tente de novo.")
    r = await c.manda("oi", "carla")

    # Depois de o limite passar, a lista volta vazia (sem permissão), mas a conversa já ficou na memória.
    c.porteiro.lista = None
    leitura = await c.rede.get("/conversa", headers=c.de("carla"))
    limpar = await c.limpa("carla")
    assert (r.status_code, leitura.status_code, limpar) == (429, 403, 403), (
        f"sem permissão recebeu POST={r.status_code}, GET /conversa={leitura.status_code}, "
        f"POST /conversa/limpar={limpar}; corpo={leitura.text}"
    )


@roda
async def test_bloqueado_com_uma_resposta_em_andamento_nao_manda_nem_repete(c: Cena) -> None:
    segue = asyncio.Event()

    async def demora(_: dict[str, Any]) -> httpx.Response:
        await segue.wait()
        return recusa(403, "pessoa_bloqueada", "Você está bloqueado pela segurança.")

    numero = str(uuid.uuid4())
    c.porteiro.do_modelo = [demora]
    envio = asyncio.create_task(c.manda("olá", "bruno", numero))
    while not c.porteiro.perguntas:
        await asyncio.sleep(0)
    c.porteiro.ferramentas = []
    assert (await c.manda("outra", "bruno")).status_code == 403
    assert (await c.manda("trocada", "bruno", numero)).status_code == 403
    segue.set()
    assert (await envio).json()["motivo"] == "pessoa_bloqueada"


@roda
async def test_so_fica_na_memoria_a_conversa_de_quem_ja_foi_liberado(c: Cena) -> None:
    casos = [(429, "frequencia", "frequencia"), (503, "central_sem_resposta", "sistema_fora")]
    liberadas = c.porteiro.ferramentas
    for codigo, motivo, tipo in casos:
        # Lista vazia e a pergunta parada antes de a central dizer não: nada fica.
        c.porteiro.ferramentas = []
        c.porteiro.do_modelo = [recusa(codigo, motivo)]
        r = await c.manda("oi", "carla")
        assert (r.status_code, r.json()["motivo"]) == (codigo, tipo)
        c.porteiro.ferramentas = liberadas
        assert (await c.conversa("carla"))["mensagens"] == []
        # Com alguma ação liberada, a mesma parada é um aviso na conversa.
        assert (await c.mensagem("oi", f"ana{codigo}"))["aviso"]["tipo"] == tipo
        assert len((await c.conversa(f"ana{codigo}"))["mensagens"]) == 1
