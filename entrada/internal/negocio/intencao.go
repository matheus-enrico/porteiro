package negocio

import (
	"regexp"
	"strings"
)

// Aqui o modelo de demonstração separa quem pede um reembolso de quem só fala de um. Ele não procura o que impede o pagamento na
// mensagem toda: só aceita poucas formas de pedir, e só no começo de uma oração. Na dúvida, não é pedido: uma explicação a mais não
// custa nada, e um reembolso a mais custa dinheiro.

const (
	oracao = `(?:^|[.,;:!?\n(–—]|\s-\s)\s*`
	// O que pode vir antes do pedido sem mudar o sentido dele.
	cortesia = `(?:(?:ola|oi|bom dia|boa tarde|boa noite|assistente|porteiro|por favor|agora|entao|ok|sim|ja|ainda|tambem|so|eu|e|me|lhe|[dn]?o pedido \d+)\s+)*`
	querendo = `(?:(?:voces?|vcs?|tu)\s+)?(?:quero|queria|queremos|gostaria de|precis[oa](?: de)?|precisamos(?: de)?|podes?|podem|poderia|podia|consegues?|vamos|(?:faca o )?favor(?: de)?|peco|solicito)\s+(?:por favor\s+)?(?:me\s+|lhe\s+)?`
	que      = `(?:quero|queria|queremos|gostaria|preciso|precisamos|peco|solicito)\s+que\s+(?:(?:voce|vc|tu|o porteiro)\s+)?(?:me\s+|lhe\s+)?`
	artigo   = `(?:(?:o|a|um|uma|do|da|de|mais|outro|outra)\s+){0,2}`
	oNome    = `(?:reembolso|devolucao)\b`
	ordem    = `(?:reembolse|reembolsem|devolva|devolvam)\b`
)

var (
	// "Reembolse", "consulte e devolva", "quero que reembolse", "pode devolver".
	pedeOVerbo = regexp.MustCompile(`(?:(?:` + oracao + `|\be\s+)` + cortesia + `(?:` + que + `)?` + ordem + `|` + oracao + cortesia + querendo + `(?:reembolsar?|devolver?)\b)`)
	// "Quero o reembolso", "faça uma devolução".
	pedeONome = regexp.MustCompile(oracao + cortesia + `(?:` + querendo + `|facam?(?:-me)?\s+|(?:` + querendo + `)?faz(?:er)?\s+)` + artigo + oNome)
	// "Reembolsar 50 €", sem ninguém que peça: com um "?", é pergunta. "Reembolso de 50 €", sem verbo, nunca é pedido.
	soOVerbo = regexp.MustCompile(oracao + cortesia + `(?:reembolsar?|devolver?)\b`)

	// Antes do pedido: quem recusa, põe uma condição ou conta o que outra pessoa disse.
	antesImpede = regexp.MustCompile(`\b(?:nao|nem|nunca)\s+(?:\S+\s+)?(?:quer|precis|e para|e pra|pode|deve|reembols|devolv)|\b(?:nao|nem|nunca)\b[^.,;:!?\n]*$|\b(?:desisti|cancele|cancela)\b|` +
		oracao + `(?:e\s+)?(?:se|caso|quando)\b[^.;:!?]*$|\b(?:diss|diz|escrev|pediu|pediram|pede\b|pedem\b|mand|respond|pergunt)[^.,;:!?]*:\s*$`)
	nega = regexp.MustCompile(`\bn(?:ao|em|unca)\b|\b(?:cancelad|desfeit|anulad)[oa]\b`)
	// Depois do pedido: quem volta atrás ou pergunta. O motivo pode ter um "não", um "se" e um "devolveu".
	voltaAtras = regexp.MustCompile(oracao + `(?:nao,?\s+)?(?:cancele|cancela|esqueca|esquece|desfaca|anule|deixa (?:pra|para) la)\b|\bdesisti do reembolso\b|` +
		`\bnao (?:quero|precis[oa])\b[^.,;:!?]*\breembols`)
	// Só até "motivo", "porque" ou "pois": dali em diante, "desisti" e "não quero mais" são o motivo.
	antesDoMotivo = regexp.MustCompile(`\bdesisti\s*(?:[.,;!]|$)|\bnao (?:quero|preciso|precisa)(?: mais)?\s*(?:[.,;!]|$)|\bnao\s*(?:[.,;:!?\n]|$)|` +
		`\bnao\s+(?:o\s+)?(?:faca|facam|reembols|devolva|pague|mande)|` +
		oracao + `(?:e\s+)?(?:quando (?:e que )?(?:cai|sai|vai|chega|entra|fica|volta|sera)\b|(?:a |alguma |tem )?(?:situacao|status|novidades?|andamento|previsao)\b)`)
	motivoVem      = regexp.MustCompile(`\b(?:motivo|porque|pois)\b`)
	perguntaDepois = regexp.MustCompile(oracao + `(?:e\s+)?(?:(?:qual|quais)\b|cade\b|em que pe\b|como (?:esta|anda|ficou|vai)\b|(?:me\s+)?(?:diga|explique|confirme|mostre|verifique|consulte)\b|` +
		`(?:ou|quando|sera|precisa|posso|quem|ja (?:foi|foram|esta|saiu|caiu|pag|fiz|fez))[^.!?]*\?)`)
	jaHouve     = regexp.MustCompile(`\bja\s+(?:foi|foram|esta|saiu|sai|caiu|cai|pag|fiz|fez|aprov|conclu)|\b(?:foi|esta|ficou)\s+(?:pag|aprov|feit|conclu|negad|pendente)|\bfeit[oa]\b|\bnao\s+(?:caiu|saiu)\b|\bcancelar\b|\bfoi (?:um )?engano\b|[,;.:]\s*quem\b`)
	fimDoPedido = regexp.MustCompile(`[,;.:!?\n](?:\s|$)|\b(?:motivo|porque|pois)\b`)

	naoQuer  = regexp.MustCompile(`\b(?:nao|nem|nunca|sem|desisti)\b[^.;:!?]*\b(?:reembols|devol)`)
	desfaz   = regexp.MustCompile(`\b(?:cancel(?:e|a|em|ar)|desfa(?:ca|z|zer)|anul(?:e|a|ar)|esque(?:ca|ce|cer))\b[^.;:!?]*\b(?:reembolso|devolucao|solicitacao)\b`)
	mandaria = regexp.MustCompile(`\b` + ordem)
	// Com um valor na frase, quem escreveu "reembolsar" ou "devolve" também precisa saber que nada foi pago.
	comValor = regexp.MustCompile(`\b(?:reembolsar?|devolver?)\b`)
	falaDeUm = regexp.MustCompile(`\bsolicitac(?:ao|oes)\b|\b` + oNome)

	semAcento = strings.NewReplacer("á", "a", "à", "a", "â", "a", "ã", "a", "é", "e", "ê", "e", "í", "i", "ó", "o", "ô", "o", "õ", "o", "ú", "u", "ç", "c")
)

// simples tira maiúsculas e acentos: em Go, `\b` e `\w` não reconhecem letra com acento.
func simples(texto string) string { return semAcento.Replace(strings.ToLower(texto)) }

// pedeReembolso recebe o texto já simples e sem os valores, que têm vírgula e ponto.
func pedeReembolso(texto string) bool {
	onde := pedeOVerbo.FindStringIndex(texto)
	if onde == nil {
		// O nome também conta o que já houve: "quero o reembolso de 50 €, já foi pago?".
		if onde = achaOFraco(texto); onde == nil || jaHouve.MatchString(texto) {
			return false
		}
	}
	// O pedaço achado pode começar pelo ":" de "o cliente disse:", que conta como o que vem antes.
	antes, depois := texto[:onde[0]]+primeiraPontuacao(texto[onde[0]:onde[1]]), texto[onde[1]:]
	if antesImpede.MatchString(antes) || voltaAtras.MatchString(depois) || perguntaDepois.MatchString(depois) ||
		antesDoMotivo.MatchString(motivoVem.Split(depois, 2)[0]) {
		return false
	}
	// "Reembolse 50 € do pedido 120 não": até o motivo, um "não" é uma recusa, como "cancelado".
	if fim := fimDoPedido.FindStringIndex(depois); fim != nil {
		depois = depois[:fim[0]]
	}
	return !nega.MatchString(depois)
}

// achaOFraco acha o pedido feito com o nome, ou com o verbo sem ninguém que peça.
func achaOFraco(texto string) []int {
	if onde := pedeONome.FindStringIndex(texto); onde != nil {
		return onde
	}
	if strings.Contains(texto, "?") {
		return nil
	}
	return soOVerbo.FindStringIndex(texto)
}

func primeiraPontuacao(achado string) string {
	switch {
	case achado == "":
		return ""
	case strings.ContainsRune(".,;:!?", rune(achado[0])):
		return achado[:1]
	case achado[0] >= 'a' && achado[0] <= 'z':
		return "" // "e reembolse": a oração é a mesma
	}
	return "\n" // linha nova, parêntese ou travessão: outra oração, mas "o cliente disse: —" ainda conta
}
