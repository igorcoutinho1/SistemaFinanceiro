# Fase 25 — Calendário financeiro

Base feature/fase24. Sem migração SQL, sem alterações em funções externas, cron, notificações ou secrets. Usa tabelas e RLS existentes, requer fases 19 e 21 (e Fase 24 para os limites de cartões). Branch main preservada.

## Regras
Visão mensal por vencimento, com fuso São Paulo para hoje/atraso. Navegação anterior/próximo/hoje e seletor de mês; filtros de tipo (receita, despesa sem fatura gerenciada, fatura) e situação (todos, pendentes, liquidados, despesas em atraso). Atraso = despesa pendente com vencimento anterior a hoje. Totais e detalhes respeitam filtros. Compras gerenciadas agrupadas por cartão e data de vencimento; status misto mostra parcialmente liquidada. Pagamentos de fatura, transferências e caixinhas não entram como novos eventos financeiros. Compras legadas sem cartão vinculado são despesas individuais. Recorrências apenas já geradas, sem extrapolação. Sem edição ou baixa no calendário; atalhos para Dashboard e faturas do mês. O balanço liquidado é receita menos despesa liquidada no mês, sem saldo anterior, não saldo bancário. Calendário mostra os lançamentos por vencimento, não pela data efetiva de pagamento. Em celular, células compactas com indicadores e contagem; valores nos detalhes. Tema claro/escuro. Realtime/poll existentes atualizam quando a tela está visível. Nenhum dado enviado a terceiros.

## Homologação
1. Verificar mês atual, anterior, próximo, mudança de ano, fevereiro, seleção de dias vazios e hoje.
2. Criar dados fictícios: receita, despesa pendente, paga, atrasada, recorrente e duas compras no mesmo cartão/fatura. Confirmar agrupamento e total sem duplicar pagamento.
3. Testar filtros e totais, atalhos para Dashboard e faturas, sincronização entre contas e isolamento por família.
4. Testar responsividade e temas. Testes de modelo e integração estática foram realizados; SQL/navegador real ainda não validados pelo assistente.