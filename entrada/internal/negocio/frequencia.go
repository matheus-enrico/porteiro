package negocio

import (
	"sync"
	"sync/atomic"
	"time"
)

const janela = time.Minute

// Limite é quantas chamadas por minuto cabem, como a central disse da última vez.
type Limite struct{ valor atomic.Int64 }

// Guarda troca o limite.
func (l *Limite) Guarda(porMinuto int) { l.valor.Store(int64(porMinuto)) }

// Atual diz falso se a central nunca respondeu.
func (l *Limite) Atual() (int, bool) {
	valor := l.valor.Load()
	return int(valor), valor > 0
}

type conta struct {
	quem       Quem
	ferramenta bool
}

// Frequencia conta as chamadas de cada pessoa com cada IA no último minuto. Fica na memória.
type Frequencia struct {
	Agora func() time.Time

	trava    sync.Mutex
	recentes map[conta][]time.Time
	limpou   time.Time
}

// NovaFrequencia começa do zero.
func NovaFrequencia() *Frequencia {
	return &Frequencia{Agora: time.Now, recentes: map[conta][]time.Time{}}
}

// Espera conta a chamada e devolve zero, ou diz quanto falta para poder de novo. O uso de ferramenta tem a sua conta, e o resto do
// protocolo (entrar, listar) tem outra igual: senão, só conectar já gastaria parte do limite.
func (f *Frequencia) Espera(quem Quem, ferramenta bool, limite int) time.Duration {
	f.trava.Lock()
	defer f.trava.Unlock()
	agora := f.Agora()
	f.limpa(agora)
	esta := conta{quem, ferramenta}
	feitas := recentes(f.recentes[esta], agora)
	if len(feitas) >= limite {
		f.recentes[esta] = feitas
		return feitas[len(feitas)-limite].Add(janela).Sub(agora)
	}
	f.recentes[esta] = append(feitas, agora)
	return 0
}

// limpa esquece, uma vez por minuto, quem parou de chamar.
func (f *Frequencia) limpa(agora time.Time) {
	if agora.Sub(f.limpou) < janela {
		return
	}
	f.limpou = agora
	for esta, feitas := range f.recentes {
		if len(recentes(feitas, agora)) == 0 {
			delete(f.recentes, esta)
		}
	}
}

func recentes(feitas []time.Time, agora time.Time) []time.Time {
	for len(feitas) > 0 && agora.Sub(feitas[0]) >= janela {
		feitas = feitas[1:]
	}
	return feitas
}
