"""O que a entrada responde ao assistente."""

from dataclasses import dataclass
from typing import Any

from app.modelos.conversa import Passo

ID = "id"


class SemResposta(Exception):
    """Ninguém sabe se a ferramenta fez ou não o que se pediu."""


@dataclass(frozen=True)
class Ferramenta:
    nome: str
    descricao: str
    parametros: dict[str, Any]

    @property
    def pede_id(self) -> bool:
        """A que não pode acontecer duas vezes. O id é do assistente, e o modelo nem sabe que ele existe."""
        return ID in self.parametros.get("properties", {})

    def para_o_modelo(self) -> Passo:
        campos = {n: c for n, c in self.parametros.get("properties", {}).items() if n != ID}
        exigidos = [n for n in self.parametros.get("required", []) if n != ID]
        parametros = {**self.parametros, "properties": campos, "required": exigidos}
        return {"type": "function", "name": self.nome, "description": self.descricao, "parameters": parametros}


@dataclass(frozen=True)
class Devolvida:
    """A resposta de uma ferramenta. O texto é o que o modelo lê."""

    resultado: str
    mensagem: str
    texto: str
    solicitacao: str | None = None
    dados: dict[str, Any] | None = None


@dataclass(frozen=True)
class RespostaDoModelo:
    situacao: str
    passos: list[Passo]
    demonstracao: bool

    @property
    def texto(self) -> str:
        pedacos = [c for p in self.passos if p["type"] == "model_output" for c in p["content"]]
        return "".join(str(c.get("text", "")) for c in pedacos).strip()

    @property
    def chamadas(self) -> list[Passo]:
        return [p for p in self.passos if p["type"] == "function_call"]
