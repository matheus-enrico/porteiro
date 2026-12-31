# O que ficou para depois

Nada disto entra nesta entrega. "A especificação" é o documento original, que o dono guarda.

Tudo o que está na especificação entra. Cada entrega terá a sua conversa e o seu SPEC. A ordem pode mudar.

| Entrega | O que entra | O que a esteira ainda não faz, e a saída |
|---|---|---|
| **4. Publicação** | A `minimatch` do painel em 11.0.25 ou mais (veja abaixo da tabela); O avaliador com o Gemini barrando a publicação; `provas/compose.sh` numa máquina limpa do GitHub; a prova entre programas trocada pela identidade do Google; Testes e varreduras a cada mudança, CodeQL, Dependabot, lista de componentes e atestado de origem; Kubernetes temporário (kind); Cloud Run, Neon, Cloud-IAM e Vercel, com volta à versão anterior e salas que desligam sozinhas | A esteira termina no merge, não usa Kubernetes e não publica. O Cloud Run exige conta de cobrança: **só com aprovação do dono**, com alerta de orçamento e máximo de instâncias |
| **5. Logs para SIEM** | Fila no banco, Pub/Sub, `exportador` em Go, Grafana Cloud e OpenTelemetry | Não há fila de mensagens pronta: usar o emulador oficial do Pub/Sub nos testes |
| **6. Acabamento** | Codex de verdade; Antigravity, se aceitar o login; entrar com Google, opcional; `AMEACAS.md`; README com resultados e vídeo curto | Nada a resolver |
| **7. Tela de regras** | Editar as regras no painel, com aprovação de uma segunda pessoa e registro no histórico. Pedida pelo dono; a especificação original a deixava de fora | Nada a resolver |

**`minimatch`**: a versão 11.0.25 saiu em 2026-12-25 às 21:29 (UTC), e o projeto recusa pacote com menos de 7 dias. A entrega 3 foi construída em 2026-12-31, antes da hora. A partir de 2027-01-01 às 21:30 (UTC): `npm update minimatch` em `painel/`. Só as ferramentas de desenvolvimento a usam.

São 7 programas ao todo (`entrada`, `central`, `painel`, duas salas, `assistente` e `exportador`), e o máximo da esteira é 8. O `avaliador` mora na pasta do `assistente`: ele é uma medição, e não um programa que fica no ar.

Ordem de construção: a 7 e a 5 vêm antes da 4, porque a 4 depende de contas que só o dono pode criar. Ele pediu, em 2026-12-31, para construir em sequência e testar no fim. A ordem quem escolheu foi o Claude, e o dono pode mudá-la.

**Onde fica cada item do "Pronto quando" original**

| Item | Entrega |
|---|---|
| Ana, Bruno, Elisa, aprovação vencida ou alterada, bloqueio, regra por IA, crachá recusado, histórico protegido e histórico fora do ar | 1 |
| Tudo sobe com `docker compose up`; sala não é chamada por fora nem acessa a outra | 2 |
| `assistente` para no teto de tokens | 3, esta |
| Piora proposital no agente barra a publicação | 3 (medição, esta) e 4 (barreira) |
| Salas chegam a zero instâncias e voltam | 4 |
| Cada evento chega ao Grafana, mesmo depois de uma falha | 5 |
| Nenhuma senha ou token no Git, nos logs ou no histórico | todas |
