-- Fase 29: somente leitura, executar no SQL Editor como administrador do banco.
select tablename,rowsecurity from pg_tables where schemaname='public' and tablename in ('transactions','memberships','category_budgets','credit_cards','wallet_movements','savings_goals','savings_movements','family_notifications','notification_preferences','audit_log','recurring_expenses') order by tablename;
select schemaname,tablename,policyname,permissive,roles,cmd,qual,with_check from pg_policies where schemaname='public' and tablename in ('transactions','memberships','family_invites','category_budgets') order by tablename,policyname;
select id,public from storage.buckets where id='receipts';
select delivery_result,count(*) from public.family_notifications group by delivery_result order by count(*) desc;
