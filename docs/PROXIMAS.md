# O que ficou para depois

Nada disto entra nesta entrega. "A especificação" é o documento original, que o dono guarda.

Tudo o que está na especificação entra. Cada entrega terá a sua conversa e o seu SPEC. A ordem pode mudar.

| Entrega | O que entra | O que a esteira ainda não faz, e a saída |
|---|---|---|
| **2. Entrada e salas** | `entrada` em Go na porta 8090; `sala-pedidos` em Go e `sala-reembolsos` em Java, isoladas; tudo com Docker Compose | Cada banco pertence a uma parte só, e as salas da especificação dividem o mesmo: decidir quem é dono de cada dado. A esteira não testa Docker Compose: a prova será feita à parte |
| **3. Assistente e gastos** | `assistente` com Gemini pela `entrada`; teto de tokens por pessoa e por dia; tela de gastos; `avaliador` em Python | `esteira evals` só mede modelos do Claude: preparar a medição com o Gemini, com a meta de ficar no plano grátis |
| **4. Publicação** | Testes e varreduras a cada mudança, CodeQL, Dependabot, lista de componentes e atestado de origem; Kubernetes temporário (kind); Cloud Run, Neon, Cloud-IAM e Vercel, com volta à versão anterior e salas que desligam sozinhas | A esteira termina no merge, não usa Kubernetes e não publica. O Cloud Run exige conta de cobrança: **só com aprovação do dono**, com alerta de orçamento e máximo de instâncias |
| **5. Logs para SIEM** | Fila no banco, Pub/Sub, `exportador` em Go, Grafana Cloud e OpenTelemetry | Não há fila de mensagens pronta: usar o emulador oficial do Pub/Sub nos testes |
| **6. Acabamento** | Codex de verdade; Antigravity, se aceitar o login; entrar com Google, opcional; `AMEACAS.md`; README com resultados e vídeo curto | Nada a resolver |
| **7. Tela de regras** | Editar as regras no painel, com aprovação de uma segunda pessoa e registro no histórico. Pedida pelo dono; a especificação original a deixava de fora | Nada a resolver |

São 8 programas ao todo (`entrada`, `central`, `painel`, duas salas, `assistente`, `avaliador` e `exportador`), exatamente o máximo da esteira. Nenhuma outra peça cabe sem juntar duas.

**Onde fica cada item do "Pronto quando" original**

| Item | Entrega |
|---|---|
| Ana, Bruno, Elisa, aprovação vencida ou alterada, bloqueio, regra por IA, crachá recusado, histórico protegido e histórico fora do ar | 1 |
| Tudo sobe com `docker compose up`; sala não é chamada por fora nem acessa a outra | 2 |
| `assistente` para no teto de tokens | 3 |
| Piora proposital no agente barra a publicação | 3 (medição) e 4 (barreira) |
| Salas chegam a zero instâncias e voltam | 4 |
| Cada evento chega ao Grafana, mesmo depois de uma falha | 5 |
| Nenhuma senha ou token no Git, nos logs ou no histórico | todas |
