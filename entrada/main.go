// A porta das IAs: confere o crachá e a frequência, e passa o resto à central. É também a única que fala com o modelo.
package main

import (
	"context"
	"errors"
	"io/fs"
	"log"
	"net/http"
	"os"
	"path/filepath"
	"strings"
	"time"

	"app/internal/dados"
)

func main() {
	porta := os.Getenv("PORT")
	if porta == "" {
		porta = "8080"
	}
	emissor := exige("KEYCLOAK_ISSUER")
	porDentro := os.Getenv("KEYCLOAK_POR_DENTRO")
	if porDentro == "" {
		porDentro = emissor
	}
	a, err := monta(enderecos{entrada: exige("URL_ENTRADA"), central: exige("URL_CENTRAL"), assistente: exige("URL_ASSISTENTE"), emissor: emissor, keycloak: porDentro}, gemini())
	if err != nil {
		log.Fatal(err)
	}
	a.rotinas(context.Background())
	servidor := &http.Server{
		Addr:              ":" + porta,
		Handler:           a.rotas,
		ReadHeaderTimeout: 5 * time.Second,
		ReadTimeout:       10 * time.Second,
		WriteTimeout:      40 * time.Second, // o modelo tem 20 segundos, fora a reserva e o acerto
		IdleTimeout:       time.Minute,
	}
	log.Fatal(servidor.ListenAndServe())
}

// gemini lê a chave do ambiente ou de um arquivo, que é como ela chega no Docker. Sem nenhum dos dois, não há chave.
func gemini() doGemini {
	chave := os.Getenv("GEMINI_API_KEY")
	if arquivo := os.Getenv("GEMINI_API_KEY_ARQUIVO"); chave == "" && arquivo != "" {
		lido, err := fs.ReadFile(os.DirFS(filepath.Dir(arquivo)), filepath.Base(arquivo))
		if err != nil && !errors.Is(err, os.ErrNotExist) {
			log.Fatal("não consegui ler GEMINI_API_KEY_ARQUIVO")
		}
		chave = string(lido)
	}
	modelo := os.Getenv("GEMINI_MODELO")
	if modelo == "" {
		modelo = "gemini-3.5-flash-lite"
	}
	return doGemini{endereco: dados.EnderecoDoGemini, chave: strings.TrimSpace(chave), modelo: modelo}
}

func exige(nome string) string {
	valor := os.Getenv(nome)
	if valor == "" {
		log.Fatal("falta " + nome + ". Veja .env.example")
	}
	return valor
}
