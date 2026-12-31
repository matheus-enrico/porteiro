package negocio

import (
	"context"
	"log/slog"
	"time"
)

const (
	entrePerguntas = 30 * time.Second
	semResposta    = time.Second
	// 15 envios por minuto: a primeira recusa chega à central em menos de 5 segundos, e um ataque vira no máximo 20 pedidos a ela.
	entreEnvios = 4 * time.Second
)

// VigiaLimite pergunta o limite à central a cada 30 segundos. Enquanto ela nunca respondeu, a cada segundo.
func VigiaLimite(ctx context.Context, central Central, limite *Limite) {
	for {
		valor, err := central.Regras(ctx)
		if err == nil {
			limite.Guarda(valor)
		} else {
			slog.Warn("a central não disse o limite", "erro", err)
		}
		espera := entrePerguntas
		if _, sabe := limite.Atual(); !sabe {
			espera = semResposta
		}
		if !dorme(ctx, espera) {
			return
		}
	}
}

// MandaRecusas manda à central, de tempos em tempos, o que foi recusado.
func MandaRecusas(ctx context.Context, central Central, recusas *Recusas) {
	for dorme(ctx, entreEnvios) {
		recusas.Manda(ctx, central)
	}
}

func dorme(ctx context.Context, quanto time.Duration) bool {
	select {
	case <-ctx.Done():
		return false
	case <-time.After(quanto):
		return true
	}
}
