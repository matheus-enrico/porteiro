package main

import (
	"context"
	"net/http"

	"app/internal/dados"
	"app/internal/negocio"
	"app/internal/rotas"
)

// enderecos: o emissor é o nome do Keycloak para quem faz login, e keycloak, por onde a entrada o acha. No Docker, são diferentes.
type enderecos struct{ entrada, central, emissor, keycloak string }

// aplicacao junta as partes. As rotinas correm até o contexto acabar.
type aplicacao struct {
	rotas   http.Handler
	central dados.Central
	limite  *negocio.Limite
	recusas *negocio.Recusas
}

func monta(e enderecos) (aplicacao, error) {
	assinatura, err := negocio.NovaAssinatura()
	if err != nil {
		return aplicacao{}, err
	}
	publica, err := assinatura.Publica()
	if err != nil {
		return aplicacao{}, err
	}
	a := aplicacao{central: dados.NovaCentral(e.central, assinatura), limite: &negocio.Limite{}, recusas: negocio.NovasRecusas()}
	conferente := negocio.NovoConferente(negocio.NovoChaveiro(dados.NovoKeycloak(e.emissor, e.keycloak)), e.emissor, e.entrada, e.central)
	a.rotas = rotas.Novas(rotas.Porta{Entrada: e.entrada, Emissor: e.emissor, Chave: publica, Conferente: conferente, Limite: a.limite,
		Frequencia: negocio.NovaFrequencia(), Recusas: a.recusas, Central: a.central})
	return a, nil
}

func (a aplicacao) rotinas(ctx context.Context) {
	go negocio.VigiaLimite(ctx, a.central, a.limite)
	go negocio.MandaRecusas(ctx, a.central, a.recusas)
}
