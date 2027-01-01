# As regras moram no banco

- Regra lida para decidir vem de `regras.agora()`, uma vez e só depois de segurar a trava. Lida antes, pode já ser outra quando a trava chega. A permissão (`exigeTela`) também: conferida só antes, a revisão de segurança reprovou. Ver [[tarefas/2026-12-29-bloquear-e-aguentar]].
- As regras de uma proposta não se leem e reescrevem no caminho: o `painel` manda o texto como veio. `JSON.parse` esconde campo repetido e arredonda número.
- Regra nova? Ponha em `Regras`, `LeitorDeRegras`, `ConferenciaDasRegras`, `ConteudoDasRegras` e `MudancasDasRegras`. Esquecer a última esconde a mudança de quem aprova. No `painel`, também em `LIMITES` e `emPalavras` (`lib/regras.ts`), e em `aplica` e `mudancasEntre` (`lib/rascunho.ts`): `aplica` monta o conteúdo inteiro, e a regra esquecida faz toda proposta ser recusada.
- Roteiro que muda regra pelo painel usa também `roteiros/_painel.sh`.
- Editar `politicas.yaml` e reiniciar troca as regras do banco e cancela a proposta aberta.
- Teste da `central` que muda regra ou usa outro arquivo precisa de banco próprio (`usaBancoNovo`, ou estender `RegrasTeste`): senão estraga os outros. Quem estende `RegrasTeste` divide um banco só, e a ordem das classes varia: leia todas as páginas da fila.
- Roteiro que muda regra começa com `source` de `roteiros/_regras.sh`, que devolve as de antes ao sair.
- Campo novo numa resposta da `central` muda também o tipo e o teste de contrato do `painel`. Só `scripts/contrato.sh` acusa: `verificar.sh central` passa sem ver.
