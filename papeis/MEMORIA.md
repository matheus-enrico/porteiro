# Etapa MEMÓRIA

Quem faz é o CONSTRUTOR, no fim de cada parte.

1. Algo deu trabalho, ou surpreenderia quem mexer aqui depois? `memoria/tarefas/<AAAA-MM-DD>-<resumo>.md`, com até 10 linhas: o quê e por quê. Num conserto, complete a nota que já existe. O que foi feito, o git já conta: não repita.
2. Houve uma escolha que vale para as próximas tarefas? `memoria/decisoes/<NNNN>-<resumo>.md`, com decisão, motivo e consequência.
3. Houve um erro que pode se repetir? `memoria/licoes/<AAAA-MM>-<resumo>.md`, com o erro, a causa e como evitar.
4. Mudou um padrão ou uma camada? Atualize `convencoes.md` ou `arquitetura.md`.
5. Nota nova em `decisoes/` ou `licoes/` ganha uma linha no `INDEX.md`, dizendo quando ler.
6. Ligue as notas relacionadas: `[[decisoes/0001-memoria-no-mesmo-pr]]`.

A maioria das partes não precisa de nota nenhuma. Nota que não muda o que o próximo agente faria só atrapalha: não escreva, e apague a que envelheceu.

Limites: 40 linhas por nota e 40 no `INDEX.md`. Se o índice passar disso, junte linhas parecidas.
Nunca copie conversa, senha ou chave.

Antes do commit, rode `scripts/checar-memoria.sh`.
