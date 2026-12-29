# Fica entre os roteiros e a aplicação e guarda cada pedido e cada resposta, para scripts/ataques.py usar depois.
# Só copia os bytes, nos dois sentidos: a aplicação e quem a chama não percebem.
# Uso: python3 -I gravador.py <pasta> <parte>:<porta de sempre>:<porta em que a aplicação ficou>...
# Cada conexão vira um arquivo <parte>-<número>, com blocos de: instante, sentido (0 pedido, 1 resposta), tamanho e bytes.
import asyncio, itertools, struct, sys, time

LIMITE = 32 << 20  # por conexão: passou disso, continua copiando, mas para de guardar
numeros = itertools.count(1)


async def copia(sentido, de, para, arquivo, visto, no_fim):
    try:
        while dados := await de.read(65536):
            visto[0] += len(dados)
            if visto[0] <= LIMITE:
                arquivo.write(struct.pack("<dBI", time.time(), sentido, len(dados)) + dados)
            para.write(dados)
            await para.drain()
    except OSError:
        pass
    finally:
        try:
            no_fim()
        except (OSError, RuntimeError):
            pass


def atende(pasta, parte, porta):
    async def um(ler, escrever):
        for endereco in ("127.0.0.1", "::1"):
            try:
                ler2, escrever2 = await asyncio.open_connection(endereco, porta)
                break
            except OSError:
                continue
        else:
            escrever.close()
            return
        visto = [0]
        with open(f"{pasta}/{parte}-{next(numeros)}", "wb", buffering=0) as arquivo:
            # Quem chama pode acabar de falar e continuar ouvindo: só fecho o lado que acabou.
            await asyncio.gather(
                copia(0, ler, escrever2, arquivo, visto, escrever2.write_eof),
                copia(1, ler2, escrever, arquivo, visto, escrever.close),
            )
        escrever2.close()

    return um


async def principal(pasta, *partes):
    servidores = []
    for item in partes:
        parte, de, para = item.split(":")
        for endereco in ("127.0.0.1", "::1"):
            try:
                servidores.append(await asyncio.start_server(atende(pasta, parte, int(para)), endereco, int(de), limit=1 << 20))
            except OSError:
                if endereco == "127.0.0.1":
                    raise  # sem IPv6 dá para viver; sem este, não
    await asyncio.gather(*(s.serve_forever() for s in servidores))


asyncio.run(principal(*sys.argv[1:]))
