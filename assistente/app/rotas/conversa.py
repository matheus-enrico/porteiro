from typing import Annotated, Any
from uuid import UUID

from fastapi import APIRouter, Depends, Request
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from pydantic import BaseModel, ConfigDict, Field

from app.modelos.conversa import Conversa, Mensagem, Parou
from app.servicos.conversas import Conversas
from app.servicos.crachas import Crachas, Pessoa

rotas = APIRouter()


class MensagemNova(BaseModel):
    model_config = ConfigDict(extra="forbid", str_strip_whitespace=True)

    id: UUID
    texto: Annotated[str, Field(min_length=1, max_length=1000)]


class AcaoFeita(BaseModel):
    """Vem da resposta do Porteiro."""

    model_config = ConfigDict(from_attributes=True)

    ferramenta: str
    pedido: str | None
    valor: str | None
    resultado: str
    mensagem: str
    solicitacao: str | None
    dados: dict[str, Any] | None


class AvisoDado(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    tipo: str
    texto: str
    volta_em: str | None


class MensagemRespondida(BaseModel):
    """A resposta é o texto da IA, não conferido. O que aconteceu está em feito."""

    model_config = ConfigDict(from_attributes=True)

    id: str
    texto: str
    resposta: str | None
    feito: list[AcaoFeita]
    aviso: AvisoDado | None
    respondendo: bool


class ConversaInteira(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    mensagens: list[MensagemRespondida]
    demonstracao: bool | None


class RespostaDaMensagem(BaseModel):
    mensagem: MensagemRespondida
    demonstracao: bool | None


async def _pessoa(
    pedido: Request, lido: Annotated[HTTPAuthorizationCredentials | None, Depends(HTTPBearer(auto_error=False))]
) -> Pessoa:
    if lido is None:
        raise Parou("cracha_invalido", "Falta o crachá.")
    crachas: Crachas = pedido.app.state.crachas
    return await crachas.confere(lido.credentials)


def _conversas(pedido: Request) -> Conversas:
    conversas: Conversas = pedido.app.state.conversas
    return conversas


QuemPede = Annotated[Pessoa, Depends(_pessoa)]
AsConversas = Annotated[Conversas, Depends(_conversas)]


def _inteira(conversa: Conversa) -> ConversaInteira:
    return ConversaInteira.model_validate(conversa)


@rotas.get("/conversa")
async def le(pessoa: QuemPede, conversas: AsConversas) -> ConversaInteira:
    return _inteira(await conversas.le(pessoa))


@rotas.post("/conversa/mensagens")
async def manda(pessoa: QuemPede, conversas: AsConversas, nova: MensagemNova) -> RespostaDaMensagem:
    conversa, mensagem = await conversas.manda(pessoa, str(nova.id), nova.texto)
    return RespostaDaMensagem(mensagem=_uma(mensagem), demonstracao=conversa.demonstracao)


def _uma(mensagem: Mensagem) -> MensagemRespondida:
    return MensagemRespondida.model_validate(mensagem)


@rotas.post("/conversa/limpar", status_code=204)
async def limpa(pessoa: QuemPede, conversas: AsConversas) -> None:
    await conversas.limpa(pessoa)
