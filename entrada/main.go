// A porta das IAs: confere o crachá e a frequência, e passa o resto à central.
package main

import (
	"context"
	"log"
	"net/http"
	"os"
	"time"
)

func main() {
	porta := os.Getenv("PORT")
	if porta == "" {
		porta = "8080"
	}
	a, err := monta(enderecos{entrada: exige("URL_ENTRADA"), central: exige("URL_CENTRAL"), emissor: exige("KEYCLOAK_ISSUER")})
	if err != nil {
		log.Fatal(err)
	}
	a.rotinas(context.Background())
	servidor := &http.Server{
		Addr:              ":" + porta,
		Handler:           a.rotas,
		ReadHeaderTimeout: 5 * time.Second,
		ReadTimeout:       10 * time.Second,
		WriteTimeout:      20 * time.Second,
		IdleTimeout:       time.Minute,
	}
	log.Fatal(servidor.ListenAndServe())
}

func exige(nome string) string {
	valor := os.Getenv(nome)
	if valor == "" {
		log.Fatal("falta " + nome + ". Veja .env.example")
	}
	return valor
}
