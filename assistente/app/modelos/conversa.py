"""A conversa de uma pessoa, como fica na memória."""

from dataclasses import dataclass, field
from typing import Any

# Um passo da conversa no formato do modelo. O que ele mandou volta a ele sem mudar.
Passo = dict[str, Any]


@dataclass(frozen=True)
class Aviso:
    """Por que a mensagem parou, ou por que nem começou. O tipo é para outro programa ler."""

    tipo: str
    texto: str
    volta_em: str | None = None


class Parou(Exception):
    """Não dá para seguir."""

    def __init__(self, tipo: str, texto: str, volta_em: str | None = None) -> None:
        super().__init__(tipo)
        self.aviso = Aviso(tipo, texto, volta_em)


@dataclass(frozen=True)
class Acao:
    """O que foi feito, pela resposta do Porteiro, e nunca pelo texto do modelo."""

    ferramenta: str
    pedido: str | None
    valor: str | None
    resultado: str
    mensagem: str
    solicitacao: str | None = None
    dados: dict[str, Any] | None = None
    id: str | None = None


@dataclass
class Mensagem:
    id: str
    texto: str
    passos: list[Passo]
    resposta: str | None = None
    feito: list[Acao] = field(default_factory=list)
    aviso: Aviso | None = None
    respondendo: bool = True

    def anota(self, acao: Acao) -> None:
        """O mesmo reembolso pedido de novo é o mesmo: fica só o resultado mais recente."""
        self.feito = [a for a in self.feito if a.id is None or a.id != acao.id] + [acao]

    def escreve(self, texto: str) -> None:
        if texto:
            self.resposta = f"{self.resposta}\n\n{texto}" if self.resposta else texto


@dataclass
class Conversa:
    usada_em: float
    mensagens: list[Mensagem] = field(default_factory=list)
    demonstracao: bool | None = None  # só se sabe depois da primeira resposta
    liberada: bool = False  # o Porteiro já disse que esta pessoa pode usar o assistente

    def ocupada(self) -> bool:
        return any(m.respondendo for m in self.mensagens)

    def acha(self, numero: str) -> Mensagem | None:
        return next((m for m in self.mensagens if m.id == numero), None)
