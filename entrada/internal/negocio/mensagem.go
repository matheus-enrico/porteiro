package negocio

import "encoding/json"

// Mensagem é o que vai para a central ou volta dela, sem ninguém mexer no conteúdo.
type Mensagem struct {
	Codigo     int
	Cabecalhos map[string][]string
	Corpo      []byte
}

// UsaFerramenta diz em que conta a mensagem entra. É só o nome do método no protocolo: que ferramenta é, a entrada não sabe. O que
// ela não consegue ler conta como ferramenta: senão, bastaria um JSON que só a central entende para ter o dobro do limite.
func UsaFerramenta(corpo []byte) bool {
	// Mapa, e não struct: a struct aceitaria "METHOD" no lugar de "method", e a central, não.
	var campos map[string]json.RawMessage
	if json.Unmarshal(corpo, &campos) != nil {
		return true
	}
	var metodo string
	if json.Unmarshal(campos["method"], &metodo) != nil {
		return true
	}
	return metodo == "tools/call"
}
