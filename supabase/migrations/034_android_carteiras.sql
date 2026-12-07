-- Fase 34: saldos acumulados e movimentações Android. Execute após 033.
begin;
create or replace function public.android_wallet_snapshot(p_group uuid,p_before date)
returns jsonb language plpgsql stable security invoker set search_path='' as $$
declare result jsonb; start_month date;
begin
 if auth.uid() is null or public.phase31_role(p_group) is null or p_before is null
 or p_before not between date '2020-02-01' and date '2101-01-01' or extract(day from p_before)<>1
 then raise exception using errcode='42501',message='Grupo ou período inválido';end if;
 start_month:=(p_before-interval '1 month')::date;
 with paid as (
  select t.due_date,coalesce(nullif(t.wallet_name,''),'Conta Principal') as wallet,
    case when t.type='income' then t.amount else -t.amount end as delta
  from public.transactions t where t.financial_group_id=p_group and t.status='paid' and t.type in ('income','expense') and t.due_date<p_before
 ), goals as (select g.wallet_name,g.delta from public.phase17_wallet_totals(p_group,p_before) g),
 deltas as (
  select v.wallet,0::numeric as delta from (values('Conta Principal'),('Vale Alimentação'),('Cartão de Crédito'),('Reserva'),('Caixinhas')) v(wallet)
  union all select wallet,delta from paid
  union all select m.source_wallet,-m.amount from public.wallet_movements m where m.financial_group_id=p_group and m.movement_date<p_before
  union all select m.destination_wallet,m.amount from public.wallet_movements m where m.financial_group_id=p_group and m.movement_date<p_before
  union all select g.wallet_name,g.delta from goals g
  union all select 'Caixinhas',-g.delta from goals g
 ), totals as (select wallet,sum(delta) as value from deltas group by wallet)
 select jsonb_build_object('group',p_group,'before',p_before,
 'balances',(select jsonb_object_agg(wallet,value) from totals),
 'previous',(select coalesce(sum(delta),0) from paid where due_date<start_month),
 'consolidated',(select coalesce(sum(delta),0) from paid),
 'movements',coalesce((select jsonb_agg(to_jsonb(w) order by w.movement_date desc,w.id) from (
 select m.id,m.financial_group_id,m.kind,m.source_wallet,m.destination_wallet,m.amount,m.movement_date,m.reversal_of,
 exists(select 1 from public.wallet_movements r where r.financial_group_id=p_group and r.reversal_of=m.id) as reversed
 from public.wallet_movements m where m.financial_group_id=p_group and m.movement_date>=start_month and m.movement_date<p_before
 order by m.movement_date desc,m.id limit 300) w),'[]'::jsonb),
 'movement_count',(select count(*) from public.wallet_movements m where m.financial_group_id=p_group and m.movement_date>=start_month and m.movement_date<p_before)
 ) into result;
 return result;
end $$;
revoke all on function public.android_wallet_snapshot(uuid,date) from public,anon,authenticated;
grant execute on function public.android_wallet_snapshot(uuid,date) to authenticated;
notify pgrst,'reload schema';
commit;
select proname,prosecdef as security_definer,has_function_privilege('authenticated',oid,'EXECUTE') as authenticated_execute,
not has_function_privilege('anon',oid,'EXECUTE') as anonymous_blocked
from pg_proc where oid=to_regprocedure('public.android_wallet_snapshot(uuid,date)');
