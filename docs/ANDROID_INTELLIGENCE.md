# Android 1.7.0 — planejamento e inteligência financeira (em desenvolvimento)

- Base homologada: 1.6.0. Branch oficial: feature/android-native-offline.
- Em Análises, consultar histórico de 12 meses, projeções de três meses, orçamento atual e distribuição familiar por autor. Os dados históricos são agregados por mês, sem guardar transações individuais adicionais. Consultas limitadas a 20 mil registros, 1.000 orçamentos e 1.000 autores. Quando a consulta falha, não apresentar valores fictícios.
- Reutiliza transactions, category_budgets e phase26_summary, com token do usuário, grupo filtrado e revalidação do vínculo antes de persistir. Não altera a web ou o banco. A cópia é armazenada no snapshot criptografado existente e segue a validade offline de 24 horas para acesso. A análise é atualizada quando a tela Análises está aberta, com intervalo mínimo de cinco minutos; o horário da última consulta é mostrado.
- Orçamentos: leitura e comparação com despesas pagas (não inclui pendências). Limites atuais, sem histórico. Cadastro, edição e exclusão ainda pela web.
- Resultado acumulado não equivale a patrimônio líquido. Projeção baseada em lançamentos registrados, sem simular gastos ausentes ou saldo bancário.
- Notificações: JobScheduler periódico de 30 minutos, sujeito ao Android. Lembretes locais de despesas do mês a partir da última cópia válida; sem FCM ou sincronização financeira em segundo plano. Download Wi-Fi opcional, confirmação do instalador e limpeza de cache próprio após substituição do pacote.
- Pendências: CRUD nativo dos orçamentos; evolução patrimonial real; seleção histórica, comparação de períodos fechados; alertas adicionais, integração das preferências do Supabase e FCM; testes de dispositivo e isolamento familiar. Beta de homologação, não versão estável.

## Validação

Workflow existente Android Beta - APK: testes de modelos Java, assembleDebug, lintDebug, assinatura permanente, compatibilidade com o APK 1.6.0 e teste de atualização no emulador. Release beta somente após sucesso. Sem migração SQL. Teste também no aparelho com duas contas da mesma família e famílias distintas; confira histórico, pagamentos, orçamentos e comportamento offline, revogação de sessão, notificações e atualização preservando dados. Não usar APK assinado com chave de desenvolvimento para atualizar uma instalação oficial.

## 1.7.1 — gerenciamento de orçamentos
Execute a migração 038 no Supabase SQL Editor antes de testar gravações. Ela cria apenas a RPC android_budget_operation, com validação de administrador no servidor, grupo obrigatório e comparação do limite anterior para evitar sobrescrever mudanças concorrentes. A edição modifica apenas o teto; para trocar categoria, crie outro orçamento e remova o antigo. Operações online, sem fila. O comparativo utiliza os dois meses anteriores encerrados, sem misturar o mês corrente. Patrimônio real e Firebase permanecem pendentes.
