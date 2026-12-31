package rotas

import (
	"context"
	"errors"
	"log/slog"
	"net/http"

	"app/internal/negocio"
)

const provaDeQuemChama = "X-Prova"

type respostaDoModelo struct {
	Situacao     string          `json:"situacao"`
	Passos       []negocio.Passo `json:"passos"`
	Modelo       string          `json:"modelo"`
	Demonstracao bool            `json:"demonstracao"`
}

// modelo confere, nesta ordem, a prova do assistente, o tamanho, o crachá, a frequência (na mesma conta de /mcp) e o formato.
func (p Porta) modelo(w http.ResponseWriter, r *http.Request) {
	if err := p.Prova.Confere(r.Context(), r.Header.Get(provaDeQuemChama)); err != nil {
		slog.Warn("alguém chamou /modelo sem ser o assistente", "erro", err)
		p.Recusas.Conta("Uso do modelo sem a prova do assistente", origem(r), negocio.Quem{})
		w.Header().Set(provaDeQuemChama, "recusada") // diz ao assistente que o recusado foi ele, e não a pessoa
		explica(w, problema{Titulo: "Sem permissão", Codigo: http.StatusForbidden, Detalhe: "Aqui só o assistente chama.", Motivo: "sem_permissao"})
		return
	}
	corpo, ok := le(w, r, negocio.PerguntaMaxima)
	if !ok {
		return
	}
	cracha := doCabecalho(r.Header.Get("Authorization"))
	ctx, solta := context.WithTimeout(r.Context(), esperaDaCentral)
	defer solta()
	quem, err := p.Conferente.Confere(ctx, cracha)
	if err == nil && !quem.DoAssistente() {
		err = negocio.ErroDeLugar{Quem: quem}
	}
	if err != nil {
		p.recusaCracha(w, r, err)
		return
	}
	if !p.cabe(w, r, quem, corpo) {
		return
	}
	pergunta, err := negocio.LePergunta(corpo)
	if err != nil {
		recusar(w, http.StatusBadRequest, "Dado errado", err.Error())
		return
	}
	resposta, err := p.Modelo.Pergunta(r.Context(), cracha, pergunta, len(corpo))
	if err != nil {
		p.recusaPergunta(w, r, quem, err)
		return
	}
	if resposta.Passos == nil {
		resposta.Passos = []negocio.Passo{}
	}
	responder(w, http.StatusOK, respostaDoModelo{resposta.Situacao, resposta.Passos, p.Modelo.Modelo(), p.Demonstracao})
}

func (p Porta) recusaPergunta(w http.ResponseWriter, r *http.Request, quem negocio.Quem, err error) {
	var nao negocio.NaoReservou
	if errors.As(err, &nao) {
		p.naoReservou(w, r, quem, nao)
		return
	}
	slog.Warn("uma pergunta ao modelo ficou sem resposta", "erro", err)
	const outraVez = "O modelo não respondeu. Tente de novo daqui a pouco."
	switch {
	case errors.Is(err, negocio.ErrModeloOcupado):
		explica(w, problema{Titulo: "Modelo ocupado", Codigo: http.StatusServiceUnavailable, Detalhe: outraVez, Motivo: "modelo_ocupado"})
	case errors.Is(err, negocio.ErrPerguntaRecusada):
		explica(w, problema{Titulo: "Modelo recusou", Codigo: http.StatusBadGateway, Detalhe: outraVez, Motivo: "modelo_recusou"})
	case errors.Is(err, negocio.ErrModeloSemResposta):
		explica(w, problema{Titulo: "Modelo sem resposta", Codigo: http.StatusServiceUnavailable, Detalhe: outraVez, Motivo: "modelo_sem_resposta"})
	default:
		explica(w, problema{Titulo: "Sistema fora do ar", Codigo: http.StatusServiceUnavailable, Detalhe: "Tente de novo daqui a pouco.", Motivo: "central_sem_resposta"})
	}
}

// naoReservou repete o que a central disse. A recusa entra no histórico somada por minuto, como a da frequência.
func (p Porta) naoReservou(w http.ResponseWriter, r *http.Request, quem negocio.Quem, nao negocio.NaoReservou) {
	titulo := "Sem permissão"
	switch nao.Codigo {
	case http.StatusUnauthorized: // venceu no caminho
		recusar(w, nao.Codigo, "Crachá recusado", "O crachá não vale. Entre de novo.")
		return
	case http.StatusTooManyRequests:
		titulo = "Limite do dia"
		p.Recusas.Conta("Limite de tokens do dia atingido", origem(r), quem)
	default:
		p.Recusas.Conta("Uso do modelo negado: "+nao.Detalhe, origem(r), quem)
	}
	explica(w, problema{Titulo: titulo, Codigo: nao.Codigo, Detalhe: nao.Detalhe, Motivo: nao.Motivo, VoltaEm: nao.VoltaEm})
}
