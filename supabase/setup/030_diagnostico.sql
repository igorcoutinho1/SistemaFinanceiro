-- Somente leitura, não mostra URLs nem credenciais.
select jsonb_build_object(
 'bucket_publico',(select public from storage.buckets where id='receipts'),
 'politicas_fase30',(select count(*) from pg_policies where schemaname='storage' and tablename='objects' and policyname like 'phase30_%'),
 'tabelas_sem_rls',(select coalesce(jsonb_agg(tablename order by tablename),'[]'::jsonb) from pg_tables where schemaname='public' and tablename in ('transactions','memberships','category_budgets','credit_cards','wallet_movements','savings_goals','savings_movements','family_notifications','notification_preferences','audit_log','recurring_expenses','family_invites') and not rowsecurity),
 'referencias_fora_padrao',(select count(*) from public.transactions where receipt_url is not null and receipt_url !~ '^https://bwohtlstxxbbinfqbjjm\.supabase\.co/storage/v1/object/public/receipts/[a-zA-Z0-9_-]{1,150}\.[a-zA-Z0-9]{1,12}$'),
 'referencias_sem_objeto',(select count(*) from public.transactions t where t.receipt_url like 'https://bwohtlstxxbbinfqbjjm.supabase.co/storage/v1/object/public/receipts/%' and not exists(select 1 from storage.objects o where o.bucket_id='receipts' and t.receipt_url='https://bwohtlstxxbbinfqbjjm.supabase.co/storage/v1/object/public/receipts/'||o.name)),
 'arquivos_entre_familias',(select count(*) from (select receipt_url from public.transactions where receipt_url is not null group by receipt_url having count(distinct financial_group_id)>1) q),
 'politicas_transacoes',(select coalesce(jsonb_agg(jsonb_build_object('nome',policyname,'operacao',cmd,'tipo',permissive,'roles',roles,'using',qual,'check',with_check) order by policyname),'[]'::jsonb) from pg_policies where schemaname='public' and tablename='transactions')
) as diagnostico;
