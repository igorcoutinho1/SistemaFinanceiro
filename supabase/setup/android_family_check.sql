-- Diagnóstico opcional, somente leitura. Execute no SQL Editor após a fase 32.
begin read only;
select
 (select relrowsecurity from pg_class where oid='public.memberships'::regclass) as memberships_rls,
 (select relrowsecurity from pg_class where oid='public.transactions'::regclass) as transactions_rls,
 exists(select 1 from pg_policies where schemaname='public' and tablename='transactions' and policyname='phase31_family_guard' and permissive='RESTRICTIVE') as family_guard,
 exists(select 1 from pg_policies where schemaname='public' and tablename='memberships' and policyname='phase31_membership_read_guard' and permissive='RESTRICTIVE') as membership_guard,
 not has_table_privilege('authenticated','public.memberships','INSERT,UPDATE,DELETE') as direct_membership_changes_blocked,
 not has_table_privilege('anon','public.transactions','SELECT') as anonymous_read_blocked,
 has_function_privilege('authenticated','public.android_create_transaction(uuid,uuid,text,text,date,numeric,text,text,text)','EXECUTE') as authenticated_rpc,
 not has_function_privilege('anon','public.android_create_transaction(uuid,uuid,text,text,date,numeric,text,text,text)','EXECUTE') as anonymous_rpc_blocked,
 (select count(*) from (select user_id from public.memberships group by user_id having count(*)>1) x) as duplicate_memberships,
 (select count(*) from public.memberships where financial_group_id is null or user_id is null or role is null or role::text not in ('admin','member')) as invalid_memberships,
 (select count(*) from public.android_create_receipts r join public.transactions t on t.id::text=r.transaction_id where t.financial_group_id is distinct from r.financial_group_id or t.created_by is distinct from r.actor_id) as inconsistent_android_receipts;
rollback;
