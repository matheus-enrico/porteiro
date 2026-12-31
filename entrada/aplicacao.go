package main

import (
	"context"
	"net/http"

	"app/internal/dados"
	"app/internal/negocio"
	"app/internal/rotas"
)

// enderecos: o emissor é o nome do Keycloak para quem faz login, e keycloak, por onde a entrada o acha. No Docker, são diferentes.
type enderecos struct{ entrada, central, assistente, emissor, keycloak string }

// doGemini fica vazio quando não há chave: aí responde o modelo de demonstração.
type doGemini struct{ endereco, chave, modelo string }

// aplicacao junta as partes. As rotinas correm até o contexto acabar.
type aplicacao struct {
	rotas   http.Handler
	central dados.Central
	limite  *negocio.Limite
	recusas *negocio.Recusas
	modelo  *negocio.Contador
}

func monta(e enderecos, g doGemini) (aplicacao, error) {
	assinatura, err := negocio.NovaAssinatura()
	if err != nil {
		return aplicacao{}, err
	}
	publica, err := assinatura.Publica()
	if err != nil {
		return aplicacao{}, err
	}
	a := aplicacao{central: dados.NovaCentral(e.central, assinatura), limite: &negocio.Limite{}, recusas: negocio.NovasRecusas()}
	var modelo negocio.Modelo = negocio.Demonstracao{}
	if g.chave != "" {
		modelo = dados.NovoGemini(g.endereco, g.chave, g.modelo)
	}
	a.modelo = negocio.NovoContador(modelo, a.central)
	conferente := negocio.NovoConferente(negocio.NovoChaveiro(dados.NovoKeycloak(e.emissor, e.keycloak)), e.emissor, e.entrada, e.central)
	a.rotas = rotas.Novas(rotas.Porta{Entrada: e.entrada, Emissor: e.emissor, Chave: publica, Conferente: conferente, Limite: a.limite,
		Frequencia: negocio.NovaFrequencia(), Recusas: a.recusas, Central: a.central,
		Prova: negocio.NovaProvaDoAssistente(dados.NovoAssistente(e.assistente)), Modelo: a.modelo, Demonstracao: g.chave == ""})
	return a, nil
}

func (a aplicacao) rotinas(ctx context.Context) {
	go negocio.VigiaLimite(ctx, a.central, a.limite)
	go negocio.MandaRecusas(ctx, a.central, a.recusas)
	go negocio.RepeteAcertos(ctx, a.modelo)
}
