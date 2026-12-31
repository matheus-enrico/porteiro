"""Uma conversa por pessoa, na memória, com uma mensagem respondida por vez."""

import asyncio
import json
import time
from collections.abc import Callable
from dataclasses import dataclass
from typing import Any

from app.dados.entrada import Entrada, limpo
from app.modelos.conversa import Conversa, Mensagem, Parou, Passo
from app.modelos.porteiro import Ferramenta, RespostaDoModelo
from app.servicos.acoes import Acoes
from app.servicos.crachas import Pessoa
from app.servicos.pergunta import monta, naoterminou

PERGUNTAS_POR_MENSAGEM = 6
MENSAGENS_GUARDADAS = 100
# Sem nada feito, quem não pode usar o assistente recebe a recusa, e a mensagem não fica na conversa.
RECUSAS = ("login_vencido", "sem_permissao", "pessoa_bloqueada", "ia_bloqueada", "ferramenta_bloqueada")


@dataclass(frozen=True)
class Esperas:
    """Em segundos. Os testes trocam."""

    repete_em: float = 5.5  # depois disto, a central já sabe dizer se a sala pagou
    por_mensagem: float = 60.0
    sem_uso: float = 1800.0
    relogio: Callable[[], float] = time.monotonic


def _negada(porque: str) -> str:
    return json.dumps({"resultado": "negado", "mensagem": porque}, ensure_ascii=False)


class Conversas:
    def __init__(self, entrada: Entrada, esperas: Esperas) -> None:
        self._entrada = entrada
        self._esperas = esperas
        self._acoes = Acoes(entrada, esperas.repete_em)
        self._todas: dict[str, Conversa] = {}
        self._tarefas: dict[tuple[str, str], asyncio.Task[None]] = {}

    async def le(self, pessoa: Pessoa) -> Conversa:
        await self._exige_alguma_acao(pessoa)
        return self._guardada(pessoa) or Conversa(self._esperas.relogio())

    async def limpa(self, pessoa: Pessoa) -> None:
        await self._exige_alguma_acao(pessoa)
        conversa = self._guardada(pessoa)
        if conversa is None:
            return
        if conversa.ocupada():
            raise self._ocupada()
        del self._todas[pessoa.nome]

    async def manda(self, pessoa: Pessoa, numero: str, texto: str) -> tuple[Conversa, Mensagem]:
        """O mesmo id não é processado duas vezes: quem repete espera a resposta da primeira."""
        antes = self._todas.get(pessoa.nome)
        if antes and (antes.ocupada() or antes.tem(numero)):
            # Esta não chega à central, que é quem confere as novas. Depois da espera, tudo é olhado outra vez.
            await self._exige_alguma_acao(pessoa)
        conversa = self._guardada(pessoa) or self._todas.setdefault(pessoa.nome, Conversa(self._esperas.relogio()))
        mensagem = next((m for m in conversa.mensagens if m.id == numero), None)
        if mensagem and mensagem.texto != texto:
            raise Parou("outro_texto", "Esta mensagem já foi enviada com outro texto.")
        if mensagem is None:
            mensagem = self._comeca(pessoa, conversa, numero, texto)
        if mensagem.respondendo:
            # Fechar a aba não para o que já começou.
            await asyncio.shield(self._tarefas[pessoa.nome, numero])
        return conversa, mensagem

    def _comeca(self, pessoa: Pessoa, conversa: Conversa, numero: str, texto: str) -> Mensagem:
        """Sem nenhuma espera aqui dentro: duas mensagens juntas nunca começam as duas."""
        if conversa.ocupada():
            raise self._ocupada()
        entrada: Passo = {"type": "user_input", "content": [{"type": "text", "text": texto}]}
        mensagem = Mensagem(numero, texto, [entrada])
        conversa.mensagens = [*conversa.mensagens, mensagem][-MENSAGENS_GUARDADAS:]
        tarefa = asyncio.create_task(self._cuida(pessoa, conversa, mensagem))
        self._tarefas[pessoa.nome, numero] = tarefa
        tarefa.add_done_callback(lambda _: self._tarefas.pop((pessoa.nome, numero)))
        return mensagem

    def _guardada(self, pessoa: Pessoa) -> Conversa | None:
        """Esquece as que ninguém usa há 30 minutos e devolve a desta pessoa."""
        agora = self._esperas.relogio()
        velhas = [n for n, c in self._todas.items() if agora - c.usada_em >= self._esperas.sem_uso]
        for nome in velhas:
            del self._todas[nome]
        conversa = self._todas.get(pessoa.nome)
        if conversa:
            conversa.usada_em = agora
        return conversa

    async def _exige_alguma_acao(self, pessoa: Pessoa) -> None:
        """Em toda chamada, sem cópia guardada: quem foi bloqueado perde também a conversa que já tinha."""
        if not await self._entrada.ferramentas(pessoa.cracha):
            raise Parou("sem_permissao", "Você não pode usar o assistente.")

    @staticmethod
    def _ocupada() -> Parou:
        return Parou("ocupada", "Espere a resposta da mensagem anterior.")

    async def _cuida(self, pessoa: Pessoa, conversa: Conversa, mensagem: Mensagem) -> None:
        try:
            await self._responde(pessoa, conversa, mensagem)
        except Parou as p:
            if not mensagem.feito and (p.aviso.tipo in RECUSAS or not conversa.liberada):
                conversa.mensagens.remove(mensagem)
                if not conversa.mensagens:
                    self._todas.pop(pessoa.nome, None)
                raise
            mensagem.aviso = p.aviso
        finally:
            mensagem.respondendo = False
            conversa.usada_em = self._esperas.relogio()
            if mensagem.resposta is None and mensagem.aviso is None:
                mensagem.aviso = naoterminou("algo deu errado").aviso

    async def _responde(self, pessoa: Pessoa, conversa: Conversa, mensagem: Mensagem) -> None:
        fim = self._esperas.relogio() + self._esperas.por_mensagem
        ferramentas = await self._entrada.ferramentas(pessoa.cracha)
        # Com a lista vazia, a pergunta vai assim mesmo: é a central quem diz por que recusa.
        conversa.liberada = conversa.liberada or bool(ferramentas)
        for vez in range(1, PERGUNTAS_POR_MENSAGEM + 1):
            corpo = monta(conversa, mensagem, ferramentas)
            resta = fim - self._esperas.relogio()
            if resta <= 0:
                raise naoterminou("passou do tempo")
            resposta = await self._entrada.pergunta(pessoa.cracha, corpo, resta)
            conversa.demonstracao = resposta.demonstracao
            mensagem.escreve(limpo(resposta.texto, 20_000))
            if resposta.situacao == "incomplete":
                raise naoterminou("a resposta do modelo ficou pela metade")
            if not resposta.chamadas:
                if not resposta.texto:
                    raise naoterminou("o modelo não disse nada")
                mensagem.passos += resposta.passos
                return
            if vez == PERGUNTAS_POR_MENSAGEM:
                raise naoterminou("foram passos demais para uma mensagem só")
            await self._usa(pessoa, mensagem, ferramentas, resposta, fim)

    async def _usa(
        self,
        pessoa: Pessoa,
        mensagem: Mensagem,
        ferramentas: list[Ferramenta],
        resposta: RespostaDoModelo,
        fim: float,
    ) -> None:
        """Uma de cada vez. Toda chamada ganha um resultado: sem ele, o modelo recusaria a conversa."""
        parou: Parou | None = None
        resultados: list[Passo] = []
        for chamada in resposta.chamadas:
            texto = _negada("não foi feito, porque o que veio antes parou")
            if parou is None:
                try:
                    texto = await self._uma(pessoa, mensagem, ferramentas, chamada, fim)
                except Parou as p:
                    parou, texto = p, p.aviso.texto
            resultados.append(
                {
                    "type": "function_result",
                    "name": chamada.get("name", ""),
                    "call_id": chamada.get("id", ""),
                    "result": [{"type": "text", "text": texto}],
                }
            )
        mensagem.passos += [*resposta.passos, *resultados]
        if parou:
            raise parou

    async def _uma(
        self, pessoa: Pessoa, mensagem: Mensagem, ferramentas: list[Ferramenta], chamada: dict[str, Any], fim: float
    ) -> str:
        resta = fim - self._esperas.relogio()
        if resta <= 0:
            raise naoterminou("passou do tempo")
        ferramenta = next((f for f in ferramentas if f.nome == chamada.get("name")), None)
        argumentos = chamada.get("arguments") or {}
        if ferramenta is None or not isinstance(argumentos, dict):
            return _negada("esta ferramenta não existe para esta pessoa")
        return await self._acoes.faz(pessoa, mensagem, ferramenta, argumentos, resta)
