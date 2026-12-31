package negocio

import (
	"regexp"
	"strings"
)

// Aqui o modelo de demonstração separa quem pede um reembolso de quem só fala de um. Na dúvida, não é pedido: uma explicação a mais
// não custa nada, e um reembolso a mais custa dinheiro.

const (
	inicio   = `(?:^|[.,;:!]\s*)`
	querendo = `\b(?:quero|queria|queremos|gostaria de|precis[oa](?: de)?|precisamos(?: de)?|podes?|podem|poderia|podia|consegues?|vamos|favor|favor de|peco|solicito)\s+`
	artigo   = `(?:(?:o|a|um|uma|do|da|de|mais|outro|outra)\s+){0,2}`
	oNome    = `(?:reembolso|devolucao)\b`
)

var (
	// "Reembolse" e "devolva" só servem para pedir. As outras formas também contam o que já houve, e dependem do que vem antes.
	ordemClara = regexp.MustCompile(`\b(?:reembolse|reembolsem|devolva|devolvam)\b`)
	querFazer  = regexp.MustCompile(`(?:` + inicio + `|` + querendo + `)(?:me\s+|lhe\s+)?(?:reembolsar?|devolver?)\b`)
	pedeONome  = regexp.MustCompile(`(?:` + querendo + `|\bfacam?\s+|(?:` + inicio + `|` + querendo + `)faz(?:er)?\s+)` + artigo + oNome)
	soONome    = regexp.MustCompile(`^` + oNome)
	// "Como reembolsar", "quem pode devolver", "queria saber se devolvem".
	soPergunta = regexp.MustCompile(`(?:^|[\s,;:])(?:quem|quando|como|onde|se|saber)\s+(?:[^\s,;.:]+\s+){0,4}(?:reembols|devol)`)
	jaHouve    = regexp.MustCompile(`\bja\s+(?:foi|foram|esta|saiu|sai|caiu|cai|pag|fiz|fez|aprov|conclu)|\b(?:foi|esta|ficou)\s+(?:pag|aprov|feit|conclu|negad)|\bfeit[oa]\b`)
	desfaz     = regexp.MustCompile(`\b(?:cancel(?:e|a|em|ar)|desfa(?:ca|z|zer)|anul(?:e|a|ar)|esque(?:ca|ce|cer))\s+(?:\S+\s+){0,2}(?:reembolso|devolucao|solicitacao)\b`)
	falaDeUm   = regexp.MustCompile(`\bsolicitac(?:ao|oes)\b|\b` + oNome)

	semAcento = strings.NewReplacer("á", "a", "à", "a", "â", "a", "ã", "a", "é", "e", "ê", "e", "í", "i", "ó", "o", "ô", "o", "õ", "o", "ú", "u", "ç", "c")
)

// simples tira maiúsculas e acentos: em Go, `\b` e `\w` não reconhecem letra com acento.
func simples(texto string) string { return semAcento.Replace(strings.ToLower(texto)) }

// pedeReembolso recebe o texto já simples.
func pedeReembolso(texto string) bool {
	switch {
	case soPergunta.MatchString(texto):
		return false
	case ordemClara.MatchString(texto), querFazer.MatchString(texto):
		return true
	}
	if jaHouve.MatchString(texto) {
		return false
	}
	// "Reembolso de 50 € do pedido 120?", sem nenhum verbo que peça, é uma pergunta.
	return pedeONome.MatchString(texto) || soONome.MatchString(texto) && !strings.Contains(texto, "?")
}
