// Servidor HTTP da aplicação.
package main

import (
	"context"
	"log"
	"net/http"
	"os"
	"time"

	"app/internal/dados"
	"app/internal/negocio"
	"app/internal/rotas"
)

func main() {
	porta := os.Getenv("PORT")
	if porta == "" {
		porta = "8080"
	}
	central := os.Getenv("URL_CENTRAL")
	if central == "" {
		log.Fatal("falta URL_CENTRAL: é de lá que vem a chave que confere quem chama")
	}
	banco, err := dados.Abrir(context.Background(), os.Getenv("DATABASE_URL"))
	if err != nil {
		log.Fatal(err)
	}
	servidor := &http.Server{
		Addr:              ":" + porta,
		Handler:           rotas.Novas(banco, dados.Pedidos{Banco: banco}, negocio.NovoPorteiro("central", "sala-pedidos", dados.NovasChaves(central))),
		ReadHeaderTimeout: 5 * time.Second,
		ReadTimeout:       10 * time.Second,
		WriteTimeout:      10 * time.Second,
		IdleTimeout:       time.Minute,
	}
	log.Fatal(servidor.ListenAndServe())
}
