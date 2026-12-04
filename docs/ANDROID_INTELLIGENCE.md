# Android 1.7.0 — planejamento e inteligência financeira (em desenvolvimento)

- Base homologada: 1.6.0. Branch isolada: feature/android-1.7.0-dev.
- Em Análises, consultar histórico de 12 meses, projeções de três meses, orçamento atual e distribuição familiar por autor. Os dados históricos são agregados por mês, sem guardar transações individuais adicionais. Consultas limitadas a 20 mil registros, 1.000 orçamentos e 1.000 autores. Quando a consulta falha, não apresentar valores fictícios.
- Reutiliza transactions, category_budgets e phase26_summary, com token do usuário, grupo filtrado e revalidação do vínculo antes de persistir. Não altera a web ou o banco. A cópia é armazenada no snapshot criptografado existente e segue a validade offline de 24 horas para acesso. A análise é atualizada quando a tela Análises está aberta, com intervalo mínimo de cinco minutos; o horário da última consulta é mostrado.
- Orçamentos: leitura e comparação com despesas pagas (não inclui pendências). Limites atuais, sem histórico. Cadastro, edição e exclusão ainda pela web.
- Resultado acumulado não equivale a patrimônio líquido. Projeção baseada em lançamentos registrados, sem simular gastos ausentes ou saldo bancário.
- Notificações: JobScheduler periódico de 30 minutos, sujeito ao Android. Lembretes locais de despesas do mês a partir da última cópia válida; sem FCM ou sincronização financeira em segundo plano. Download Wi-Fi opcional, confirmação do instalador e limpeza de cache próprio após substituição do pacote.
- Pendências: CRUD nativo dos orçamentos; evolução patrimonial real; seleção histórica, comparação de períodos fechados; alertas adicionais, integração das preferências do Supabase e FCM; testes de dispositivo e isolamento familiar. Não publicar a 1.7.0 até homologação.

## Validação

Workflow Android 1.7 - Validacao de desenvolvimento: testes de modelos Java, assembleDebug e lintDebug. Sem assinatura permanente, sem APK de release, sem migração SQL. Teste também no aparelho com duas contas da mesma família e famílias distintas; confira histórico, pagamentos, orçamentos e comportamento offline, revogação de sessão, notificações e atualização preservando dados. O workflow de publicação existente permanece na branch base.
