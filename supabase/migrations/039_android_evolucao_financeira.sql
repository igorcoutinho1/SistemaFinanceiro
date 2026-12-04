-- Android 1.7.2: evolução do saldo contábil registrado, não patrimônio externo.
-- Somente leitura; execute após 038.
begin;
create or replace function public.android_financial_evolution(p_group uuid,p_month date)
returns jsonb language plpgsql stable security invoker set search_path='' as $$
declare result jsonb; first_month date; end_month date;
begin
 if auth.uid() is null or public.phase31_role(p_group) is null or p_month is null
 or p_month not between date '2020-12-01' and date '2100-09-01'
 or extract(day from p_month)<>1 then
  raise exception using errcode='42501',message='Grupo ou período inválido';
 end if;
 first_month:=(p_month-interval '11 months')::date;
 end_month:=(p_month+interval '4 months')::date;
 with scoped as (
  select t.due_date,t.type,t.status,t.amount
  from public.transactions t
  where t.financial_group_id=p_group and t.due_date<end_month
   and t.type in ('income','expense') and t.status in ('paid','pending')
 ), opening as (
  select coalesce(sum(case when type='income' then amount else -amount end) filter(where status='paid'),0) as paid,
   coalesce(sum(amount) filter(where status='pending' and type='income'),0) as pending_income,
   coalesce(sum(amount) filter(where status='pending' and type='expense'),0) as pending_expense,
   count(*) filter(where status='paid') as paid_count
  from scoped where due_date<first_month
 ), monthly as (
  select date_trunc('month',due_date::timestamp)::date as month,
   coalesce(sum(case when type='income' then amount else -amount end) filter(where status='paid'),0) as paid,
   coalesce(sum(amount) filter(where status='pending' and type='income'),0) as pending_income,
   coalesce(sum(amount) filter(where status='pending' and type='expense'),0) as pending_expense,
   count(*) filter(where status='paid') as paid_count
  from scoped where due_date>=first_month group by 1
 ), periods as (
  select g::date as month from generate_series(first_month::timestamp,(end_month-interval '1 month')::timestamp,interval '1 month') g
 ), evolution as (
  select p.month,
   o.paid+sum(coalesce(m.paid,0)) over w as paid_balance,
   o.pending_income+sum(coalesce(m.pending_income,0)) over w as pending_income,
   o.pending_expense+sum(coalesce(m.pending_expense,0)) over w as pending_expense,
   o.paid_count+sum(coalesce(m.paid_count,0)) over w as paid_count
  from periods p cross join opening o left join monthly m on m.month=p.month
  window w as (order by p.month rows between unbounded preceding and current row)
 ), prior as (
  select coalesce(sum(amount) filter(where type='income' and status='pending'),0) as income,
   coalesce(sum(amount) filter(where type='expense' and status='pending'),0) as expense
  from scoped where due_date<p_month
 )
 select jsonb_build_object('group',p_group,'month',p_month,'opening_balance',o.paid,
  'prior_pending_income',pr.income,'prior_pending_expense',pr.expense,
  'points',(select jsonb_agg(to_jsonb(e) order by e.month) from evolution e))
 into result from opening o cross join prior pr;
 return result;
end $$;
revoke all on function public.android_financial_evolution(uuid,date) from public,anon,authenticated;
grant execute on function public.android_financial_evolution(uuid,date) to authenticated;
notify pgrst,'reload schema';
commit;
