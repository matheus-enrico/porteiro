# As duas salas

- Nenhuma transação cobre a chamada inteira. `ReembolsoService` e `AprovacaoService` conduzem; `DecisaoService` e `ResolucaoService` são as transações. Entre uma e outra pode ter entrado um bloqueio: cada uma confere de novo.
- Só pagar e encerrar prendem uma conexão enquanto a sala responde. A vaga (20 por sala) se pede antes de abrir a transação: ao contrário, uma sala lenta tomaria as 50 conexões.
- Ordem das travas: ação, pessoa, pedido (`pg_advisory_xact_lock(3, ...)`), solicitação. Quem fala com a sala: ação, pagamento, solicitação.
- Sem resposta não é "não pagou". Só `encerrar` responde isso, e nunca se manda pagar o mesmo id duas vezes: decidir de novo cria outro pagamento.
- `sem_resultado` olha `pagamento_id`, e não a chamada: a mesma solicitação pode ter duas aprovações.
- Nos testes, `SALAS` (`SalasDeMentira`) para, demora e perde respostas. Conte o que ela pagou, e não o que a tabela `pagamentos` diz.
- A rotina de 10 s também roda nos testes: para um pagamento continuar sem resposta, use `SALAS.encerrar(Modo.FORA)`.
