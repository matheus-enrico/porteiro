package dados

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"slices"
	"strings"
	"time"

	"app/internal/negocio"
)

const (
	esperaDoInterno   = 3 * time.Second
	conexoesGuardadas = 200
	respostaMaxima    = 1 << 20
	prova             = "X-Prova"
)

// Só isto passa de um lado para o outro. Uma lista do que passa, e não do que se tira: cabeçalho novo não vaza endereço de dentro.
var (
	vao    = []string{"Content-Type", "Accept"}
	voltam = []string{"Content-Type", "Cache-Control", "Retry-After", "Www-Authenticate"}
)

// Assinatura faz a prova de que quem chama é a entrada.
type Assinatura interface {
	Prova(para string) (string, error)
}

// Central fala com a central, sempre com a prova.
type Central struct {
	endereco   string
	assinatura Assinatura
	rede       *http.Client
}

// NovaCentral recebe o endereço configurado.
func NovaCentral(endereco string, assinatura Assinatura) Central {
	return Central{endereco: endereco, assinatura: assinatura, rede: &http.Client{
		// Sem proxy: é conversa entre programas da casa. Com poucas conexões guardadas, 100 pessoas juntas abririam uma por chamada.
		Transport:     &http.Transport{MaxIdleConns: conexoesGuardadas, MaxIdleConnsPerHost: conexoesGuardadas, IdleConnTimeout: 10 * time.Second, DisableCompression: true},
		CheckRedirect: func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse },
	}}
}

// Repassa manda a mensagem da IA a /mcp, com o crachá já conferido, e devolve o que a central respondeu.
func (c Central) Repassa(ctx context.Context, cracha string, m negocio.Mensagem) (negocio.Mensagem, error) {
	cabecalhos := filtra(m.Cabecalhos, vao)
	cabecalhos.Set("Authorization", "Bearer "+cracha)
	return c.chama(ctx, http.MethodPost, "/mcp", cabecalhos, m.Corpo)
}

// Regras pergunta quantas chamadas por minuto cabem.
func (c Central) Regras(ctx context.Context) (int, error) {
	ctx, solta := context.WithTimeout(ctx, esperaDoInterno)
	defer solta()
	resposta, err := c.chama(ctx, http.MethodGet, "/interno/regras", http.Header{}, nil)
	if err != nil {
		return 0, err
	}
	var regras struct {
		PorMinuto int `json:"chamadas_por_minuto"`
	}
	if resposta.Codigo != http.StatusOK || json.Unmarshal(resposta.Corpo, &regras) != nil || regras.PorMinuto <= 0 {
		return 0, fmt.Errorf("a central respondeu %d, sem o limite", resposta.Codigo)
	}
	return regras.PorMinuto, nil
}

type recusaMandada struct {
	Minuto     time.Time `json:"minuto"`
	Motivo     string    `json:"motivo"`
	Origem     string    `json:"origem"`
	Pessoa     string    `json:"pessoa,omitempty"`
	IA         string    `json:"ia,omitempty"`
	Quantidade int       `json:"quantidade"`
}

// Manda as recusas somadas. ErrEnvioRecusado quer dizer que não adianta mandar as mesmas de novo.
func (c Central) Manda(ctx context.Context, envio negocio.Envio) error {
	ctx, solta := context.WithTimeout(ctx, esperaDoInterno)
	defer solta()
	recusas := make([]recusaMandada, 0, len(envio.Recusas))
	for _, r := range envio.Recusas {
		recusas = append(recusas, recusaMandada{r.Minuto, r.Motivo, r.Origem, r.Quem.Pessoa, r.Quem.IA, r.Quantidade})
	}
	corpo, err := json.Marshal(map[string]any{"id": envio.ID, "recusas": recusas})
	if err != nil {
		return fmt.Errorf("escrever as recusas: %w", err)
	}
	resposta, err := c.chama(ctx, http.MethodPost, "/interno/recusas", http.Header{"Content-Type": {"application/json"}}, corpo)
	switch {
	case err != nil:
		return err
	case resposta.Codigo == http.StatusNoContent:
		return nil
	case resposta.Codigo == http.StatusBadRequest || resposta.Codigo == http.StatusRequestEntityTooLarge:
		return fmt.Errorf("%w: ela respondeu %d", negocio.ErrEnvioRecusado, resposta.Codigo)
	default:
		return fmt.Errorf("mandar as recusas: a central respondeu %d", resposta.Codigo)
	}
}

// Reserva separa os tokens da pessoa do crachá. NaoReservou é a central dizendo que não; ErrReservaSemResposta, que ninguém sabe.
func (c Central) Reserva(ctx context.Context, cracha string, g negocio.Gasto) error {
	ctx, solta := context.WithTimeout(ctx, esperaDoInterno)
	defer solta()
	corpo, err := json.Marshal(g)
	if err != nil {
		return fmt.Errorf("escrever a reserva: %w", err)
	}
	resposta, err := c.chama(ctx, http.MethodPost, "/interno/gastos", http.Header{"Content-Type": {"application/json"}, "Authorization": {"Bearer " + cracha}}, corpo)
	if err != nil {
		return fmt.Errorf("%w: %w", negocio.ErrReservaSemResposta, err)
	}
	var lida struct {
		Motivo  string `json:"motivo"`
		Detalhe string `json:"detail"`
		VoltaEm string `json:"volta_em"`
	}
	_ = json.Unmarshal(resposta.Corpo, &lida) // sem motivo, cai em "sem resposta"
	switch codigo := resposta.Codigo; {
	case codigo == http.StatusOK:
		return nil
	case codigo == http.StatusUnauthorized || (codigo == http.StatusForbidden || codigo == http.StatusTooManyRequests) && lida.Motivo != "":
		return negocio.NaoReservou{Codigo: codigo, Motivo: lida.Motivo, Detalhe: lida.Detalhe, VoltaEm: lida.VoltaEm}
	default:
		return fmt.Errorf("%w: ela respondeu %d", negocio.ErrReservaSemResposta, codigo)
	}
}

// Acerta troca a reserva pelo gasto real. ErrReservaDesconhecida quer dizer que não adianta mandar de novo.
func (c Central) Acerta(ctx context.Context, id string, uso negocio.Uso) error {
	corpo, err := json.Marshal(uso)
	if err != nil {
		return fmt.Errorf("escrever o acerto: %w", err)
	}
	resposta, err := c.chama(ctx, http.MethodPost, "/interno/gastos/"+id+"/acertar", http.Header{"Content-Type": {"application/json"}}, corpo)
	switch {
	case err != nil:
		return err
	case resposta.Codigo == http.StatusNoContent:
		return nil
	case resposta.Codigo == http.StatusNotFound || resposta.Codigo == http.StatusBadRequest:
		return fmt.Errorf("%w: ela respondeu %d", negocio.ErrReservaDesconhecida, resposta.Codigo)
	default:
		return fmt.Errorf("mandar um acerto: a central respondeu %d", resposta.Codigo)
	}
}

var errProvaRecusada = errors.New("a central não reconheceu a prova da entrada")

func (c Central) chama(ctx context.Context, metodo, caminho string, cabecalhos http.Header, corpo []byte) (negocio.Mensagem, error) {
	assinada, err := c.assinatura.Prova("central")
	if err != nil {
		return negocio.Mensagem{}, err
	}
	pedido, err := http.NewRequestWithContext(ctx, metodo, c.endereco+caminho, bytes.NewReader(corpo))
	if err != nil {
		return negocio.Mensagem{}, fmt.Errorf("chamar a central: %w", err)
	}
	pedido.Header = cabecalhos
	pedido.Header.Set(prova, assinada)
	resposta, err := c.rede.Do(pedido)
	if err != nil {
		return negocio.Mensagem{}, fmt.Errorf("chamar a central: %w", err)
	}
	defer func() { _ = resposta.Body.Close() }()
	lido, err := io.ReadAll(io.LimitReader(resposta.Body, respostaMaxima+1))
	if err != nil {
		return negocio.Mensagem{}, fmt.Errorf("ler a resposta da central: %w", err)
	}
	if len(lido) > respostaMaxima {
		return negocio.Mensagem{}, fmt.Errorf("a resposta da central passa de %d bytes", respostaMaxima)
	}
	if resposta.Header.Get(prova) != "" {
		return negocio.Mensagem{}, errProvaRecusada
	}
	return negocio.Mensagem{Codigo: resposta.StatusCode, Cabecalhos: filtra(resposta.Header, voltam), Corpo: lido}, nil
}

// filtra deixa os da lista e os do próprio protocolo (Mcp-Protocol-Version e os que vierem).
func filtra(todos map[string][]string, passam []string) http.Header {
	filtrados := http.Header{}
	for nome, valores := range todos {
		if slices.Contains(passam, nome) || strings.HasPrefix(nome, "Mcp-") {
			filtrados[nome] = slices.Clone(valores)
		}
	}
	return filtrados
}
