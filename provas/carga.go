// Carga: 100 pessoas ao mesmo tempo, cada uma com o seu crachá e o seu pedido, metade consultando e metade reembolsando.
// Recebe "<crachá> <pedido>" por linha: as 100 primeiras aquecem, e as outras 100 são medidas. Quem prepara é provas/carga.sh.
package main

import (
	"bufio"
	"crypto/rand"
	"fmt"
	"io"
	"net/http"
	"os"
	"slices"
	"strconv"
	"strings"
	"sync"
	"time"
)

const (
	pessoas  = 100
	chamadas = 50 // cada pessoa pode 60 por minuto
	meta     = 300 * time.Millisecond
)

func main() {
	folga, err := strconv.ParseFloat(os.Getenv("DESEMPENHO_FOLGA"), 64)
	if err != nil {
		folga = 1
	}
	var gente [][]string
	for leitor := bufio.NewScanner(os.Stdin); leitor.Scan(); {
		gente = append(gente, strings.Fields(leitor.Text()))
	}
	if len(gente) != 2*pessoas {
		fmt.Println("esperava 200 crachás, vieram", len(gente))
		os.Exit(1)
	}
	juntas(gente[:pessoas])
	inicio := time.Now()
	tempos, erros := juntas(gente[pessoas:])
	total := time.Since(inicio)
	slices.Sort(tempos)
	p95 := tempos[len(tempos)*95/100]
	fmt.Printf("%d pessoas ao mesmo tempo, %d chamadas em %.1f s: metade em até %d ms, 95%% em até %d ms, a pior em %d ms, %d erros\n",
		pessoas, len(tempos), total.Seconds(), tempos[len(tempos)/2].Milliseconds(), p95.Milliseconds(), tempos[len(tempos)-1].Milliseconds(), erros)
	if erros > 0 || p95 > time.Duration(float64(meta)*folga) {
		os.Exit(1)
	}
}

func juntas(gente [][]string) (tempos []time.Duration, erros int) {
	var trava sync.Mutex
	var grupo sync.WaitGroup
	for _, uma := range gente {
		grupo.Go(func() {
			// Uma conexão por pessoa, como cada IA teria.
			rede := &http.Client{Timeout: 10 * time.Second, Transport: &http.Transport{}}
			for i := range chamadas {
				demora, erro := usa(rede, uma[0], uma[1], i)
				trava.Lock()
				tempos = append(tempos, demora)
				if erro != "" {
					if erros++; erros <= 3 {
						fmt.Println(erro)
					}
				}
				trava.Unlock()
			}
		})
	}
	grupo.Wait()
	return tempos, erros
}

func usa(rede *http.Client, cracha, pedido string, i int) (time.Duration, string) {
	corpo := `{"name":"consultar_pedido","arguments":{"pedido":"` + pedido + `"}}`
	if i%2 == 1 {
		corpo = `{"name":"reembolsar_pedido","arguments":{"pedido":"` + pedido + `","valor":"5.00","motivo":"Carga","id":"` + rand.Text() + `"}}`
	}
	envio, err := http.NewRequest(http.MethodPost, os.Getenv("URL_ENTRADA")+"/mcp", strings.NewReader(`{"jsonrpc":"2.0","id":1,"method":"tools/call","params":`+corpo+`}`))
	if err != nil {
		return 0, err.Error()
	}
	envio.Header = http.Header{"Authorization": {"Bearer " + cracha}, "Content-Type": {"application/json"}, "Accept": {"application/json, text/event-stream"}}
	inicio := time.Now()
	resposta, err := rede.Do(envio)
	if err != nil {
		return time.Since(inicio), err.Error()
	}
	defer resposta.Body.Close()
	lido, err := io.ReadAll(resposta.Body)
	demora := time.Since(inicio)
	if err != nil || resposta.StatusCode != http.StatusOK || !strings.Contains(string(lido), "concluído") {
		return demora, fmt.Sprintf("%d %s", resposta.StatusCode, lido)
	}
	return demora, ""
}
