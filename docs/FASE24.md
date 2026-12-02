# Fase 24 — Gestão avançada de cartões

Base feature/fase23. Execute supabase/migrations/024_limites_cartoes.sql após fases 19 e 21, com backup prévio. Resultado: alert_percent integer e credit_limit numeric. Nenhum cron, segredo ou Edge Function novo. Preview antes de produção. Main não modificada.

Administrador cadastra limite opcional (>0, até R$1 bilhão) e percentual de alerta (1–100, padrão 80). Sem limite, não presume zero. Todos integrantes autorizados consultam; escrita restrita a admin, com revisão e idempotência. RLS, auditoria e backup existentes. Versões antigas podem salvar dados básicos sem sobrescrever limites. Sem migração, fluxo anterior continua disponível.

Limite utilizado = soma de despesas pendentes com card_id, incluindo parcelas futuras, vencidas e cartões inativos. Disponível = limite menos utilizado, podendo ser negativo. Não soma movimentos internos ou pagamentos de fatura. Baixa da fatura remove seus lançamentos do comprometimento. Legados sem card_id separados. Consolidado disponível usa apenas cartões com limite informado, parcial se houver cartão sem limite. Limites de cartões inativos também entram nos totais. Alertas visuais, não bloqueiam compras nem enviam Telegram/e-mail; Fase 20 inalterada. Registros do ERP não equivalem ao limite real do emissor. Tabela mensal últimos cinco meses, mês atual e próximos seis por vencimento e status atual, não histórico de limite; auditoria registra alterações de limite. Compromissos além desse horizonte continuam incluídos. Migração não altera compras, valores, vencimentos ou status.

## Homologação
1. Editar cartão existente, cadastrar limite e alerta, conferir dados anteriores. Limite vazio ou inválido.
2. Dados fictícios: limite 5000, 3 parcelas de 500 = utilizado 1500, disponível 3500. Pagar fatura de 500 = utilizado 1000, disponível 4000. Excluir pendente, testar cartão distinto, inativo, vencido, 80%, 100%, excedido.
3. Histórico mensal, legado, total parcial, mudar filtro de faturas sem mudar posição atual.
4. Dois usuários mesma família, outro grupo, permissões membro/admin, Realtime/poll, auditoria e backup.
5. Temas e telas. Testes reais no Supabase/navegador ainda não executados pelo assistente; modelo e integração estática verificados.