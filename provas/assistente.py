"""As duas medidas de provas/assistente.sh. Recebe os crachás pela entrada padrão, um por linha."""

import asyncio
import json
import os
import sys
import threading
import time
import uuid
from collections import Counter
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlsplit

import httpx

from app.dados.assinatura import Assinatura

TETO = 30_000
MENSAGENS = ["olá", "consulte o pedido 120", "reembolse 1 € do pedido {}, veio com defeito", "consulte o pedido 150"]


async def conversas(crachas: list[str]) -> bool:
    tempos: list[float] = []
    erros: Counter[str] = Counter()

    async def uma(pessoa: int, cracha: str) -> None:
        async with httpx.AsyncClient(trust_env=False, timeout=30, headers={"Authorization": f"Bearer {cracha}"}) as rede:
            url = os.environ["URL_ASSISTENTE"] + "/conversa/"
            for texto in MENSAGENS * 2:
                nova = {"id": str(uuid.uuid4()), "texto": texto.format(200 + pessoa)}
                inicio = time.perf_counter()
                r = await rede.post(url + "mensagens", json=nova)
                tempos.append(time.perf_counter() - inicio)
                if r.status_code != 200 or r.json()["mensagem"]["aviso"] or not r.json()["mensagem"]["resposta"]:
                    erros[r.text[:200]] += 1

    await asyncio.gather(*(uma(n, c) for n, c in enumerate(crachas)))
    tempos.sort()
    p95 = tempos[len(tempos) * 95 // 100]
    print(f"{len(crachas)} pessoas conversando ao mesmo tempo, {len(tempos)} mensagens: metade em até {tempos[len(tempos) // 2] * 1000:.0f} ms, "
          f"95% em até {p95 * 1000:.0f} ms, a pior em {tempos[-1] * 1000:.0f} ms, {erros.total()} erros {dict(erros) or ''}")
    return len(crachas) == 20 and not erros and p95 <= float(os.environ.get("DESEMPENHO_FOLGA", "1"))


def no_lugar_do_assistente(assinatura: Assinatura) -> None:
    class Chaves(BaseHTTPRequestHandler):
        def do_GET(self) -> None:
            corpo = json.dumps(assinatura.publicas()).encode()
            self.send_response(200)
            self.send_header("Content-Length", str(len(corpo)))
            self.end_headers()
            self.wfile.write(corpo)

        def log_message(self, *_: object) -> None: ...

    porta = urlsplit(os.environ["URL_ASSISTENTE"]).port or 0
    for _ in range(50):
        try:
            servidor = ThreadingHTTPServer(("0.0.0.0", porta), Chaves)
            break
        except OSError:
            time.sleep(0.2)  # o assistente ainda está saindo
    threading.Thread(target=servidor.serve_forever, daemon=True).start()


async def teto(do_assistente: str, do_painel: str) -> bool:
    assinatura = Assinatura()
    no_lugar_do_assistente(assinatura)
    # 6 KB reservam uns 9.000: no máximo 3 ao mesmo tempo.
    pergunta = {"instrucoes": "x" * 6000, "conversa": [{"type": "user_input", "content": [{"type": "text", "text": "olá"}]}], "ferramentas": []}
    maior, acabou = 0, False
    async with httpx.AsyncClient(trust_env=False, timeout=30, limits=httpx.Limits(max_connections=50)) as rede:

        async def hoje() -> int:
            r = await rede.get(os.environ["URL_CENTRAL"] + "/api/gastos/hoje", headers={"Authorization": f"Bearer {do_painel}"})
            return int(r.raise_for_status().json()["tokens"])

        async def olha() -> None:
            nonlocal maior
            while not acabou:
                maior = max(maior, await hoje())

        async def usa() -> str:
            cabecalhos = {"Authorization": f"Bearer {do_assistente}", "X-Prova": assinatura.prova()}
            r = await rede.post(os.environ["URL_ENTRADA"] + "/modelo", json=pergunta, headers=cabecalhos)
            return f"{r.status_code} {r.json().get('motivo', '')}".strip()

        olhando = asyncio.create_task(olha())
        # Duas levas: a entrada deixa 60 por minuto, e a segunda encontra o que a primeira deixou.
        levas = [Counter(await asyncio.gather(*(usa() for _ in range(20)))) for _ in range(2)]
        acabou = True
        await olhando
        fim = await hoje()
    vistos = set().union(*levas)
    print(f"20 perguntas ao mesmo tempo, duas vezes, com o teto em {TETO}: {[dict(leva) for leva in levas]}; gasto no fim {fim}, o maior visto no caminho {maior}")
    return vistos == {"200", "429 teto_do_dia"} and 0 < fim <= TETO and maior <= TETO


linhas = sys.stdin.read().split()
certo = asyncio.run(conversas(linhas) if sys.argv[1] == "conversas" else teto(*linhas))
print("ok" if certo else "FALHOU")
sys.exit(not certo)
