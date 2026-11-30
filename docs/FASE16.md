# Fase 16 — edição, busca global e comprovantes

Base: feature/fase15. Execute 015 antes de 016. Faça backup e execute supabase/migrations/016_historico_edicao.sql no SQL Editor. O resultado esperado é edit_revision | bigint | 0. O trigger invalida versões antigas; nenhuma linha financeira é alterada pela migração.

Abra o Preview feature/fase16 após a migração. A busca global pesquisa todo o grupo por título, autor, categoria, carteira ou valor, com filtros de tipo/status e páginas de 50. O Dashboard possui botões de edição e comprovante quando a revisão estiver disponível.

Permissões: admin edita lançamentos comuns de todos, inclusive pagos mediante confirmação. Membro edita apenas seus pendentes. Compras gerenciadas pendentes: título/valor/categoria; data e carteira fixas. Fatura liquidada: edição financeira bloqueada. Receitas automáticas: só valor para preservar chaves. O editor modifica uma parcela de cada vez. Admin gerencia comprovantes liquidados; membro apenas seus próprios comprovantes comuns. Comprovante de fatura substituído em todos os itens e na movimentação de pagamento. O tipo e a autoria não são editáveis.

Teste com duas contas, mês diferente, valor 1.234,56, filtros, edição concorrente (abra em ambas e salve em uma), edição de pendente próprio e alheio, tentativa de alterar fatura liquidada e troca de comprovante. Confira saldos, relatórios, sincronização e isolamento de outro grupo. Fase 15 ainda precisa de homologação financeira completa. Não misture frontend antigo e novo: a main não contabiliza movimentos da Fase 15.

O bucket receipts permanece público. Use arquivos fictícios. O upload precede a RPC: falhas podem deixar arquivos órfãos; não excluímos automaticamente o anterior. Revisão não é auditoria; histórico completo de alterações será da Fase 19. As regras antigas de baixa e exclusão permanecem; a migração não é uma revisão integral do RLS anterior. Teste SQL, Storage e operações reais antes do merge.
