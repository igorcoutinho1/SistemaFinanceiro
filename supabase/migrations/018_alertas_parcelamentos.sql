-- Fase 18: execute após 015, 016 e 017. Migração aditiva.
begin;
alter table public.transactions add column if not exists installment_series_id uuid;
create index if not exists phase18_series_idx on public.transactions(financial_group_id,installment_series_id) where installment_series_id is not null;
create unique index if not exists phase18_series_part on public.transactions(financial_group_id,installment_series_id,installment_info) where installment_series_id is not null;
create index if not exists phase18_pending_idx on public.transactions(financial_group_id,due_date) where status='pending';

-- Uma série nova é imutável. Não vincular registros antigos por heurística.
create or replace function public.phase18_guard_series()
returns trigger language plpgsql security invoker set search_path='' as $$
begin
 if tg_op='UPDATE' then
  if new.installment_series_id is distinct from old.installment_series_id then raise exception 'Identificador do parcelamento é imutável'; end if;
 elsif new.installment_series_id is not null then
  if new.installment_info is null or new.installment_info !~ '^[1-9][0-9]{0,2}/[1-9][0-9]{0,2}$'
  or split_part(new.installment_info,'/',1)::integer>split_part(new.installment_info,'/',2)::integer
  or split_part(new.installment_info,'/',2)::integer not between 2 and 360
  or new.created_by is distinct from auth.uid() then raise exception 'Parcelamento inválido'; end if;
  perform pg_advisory_xact_lock(hashtextextended(new.financial_group_id::text,15));
  if exists(select 1 from public.transactions t where t.financial_group_id=new.financial_group_id and t.installment_series_id=new.installment_series_id
     and (t.created_by is distinct from new.created_by or t.type is distinct from new.type or split_part(t.installment_info,'/',2)<>split_part(new.installment_info,'/',2))) then
   raise exception 'Série de parcelamento incompatível';
  end if;
 end if;
 return new;
end $$;
drop trigger if exists phase18_guard_series on public.transactions;
create trigger phase18_guard_series before insert or update on public.transactions for each row execute function public.phase18_guard_series();
revoke all on function public.phase18_guard_series() from public,anon,authenticated;

-- Função auxiliar interna: só candidatos pendentes. Para legados, coincidência é
-- apenas sugestão; seleção explícita pelo administrador, nunca união automática.
create or replace function public.phase18_candidates(p_group uuid,p_id text,p_mode text)
returns setof public.transactions language plpgsql stable security invoker set search_path='' as $$
declare a public.transactions%rowtype;
begin
 select * into a from public.transactions where financial_group_id=p_group and id::text=p_id;
 if not found then raise exception 'Lançamento não encontrado'; end if;
 if p_mode='single' then
  if a.card_reference_date is not null and a.status='paid' then raise exception 'Compra liquidada em fatura não pode ser excluída'; end if;
  return next a;return;
 end if;
 if a.installment_series_id is not null and p_mode in ('future','all') then
  return query select t.* from public.transactions t where t.financial_group_id=p_group
  and t.installment_series_id=a.installment_series_id and t.created_by is not distinct from a.created_by
  and t.type=a.type and t.status='pending'
  and (p_mode='all' or split_part(t.installment_info,'/',1)::integer>=split_part(a.installment_info,'/',1)::integer)
  order by t.due_date,t.id;
 elsif a.installment_series_id is null and p_mode='legacy' and a.installment_info ~ '^[1-9][0-9]{0,2}/[1-9][0-9]{0,2}$' then
  return query select t.* from public.transactions t where t.financial_group_id=p_group and t.installment_series_id is null
   and t.status='pending' and t.installment_info ~ '^[1-9][0-9]{0,2}/[1-9][0-9]{0,2}$'
   and split_part(t.installment_info,'/',2)=split_part(a.installment_info,'/',2)
   and t.type=a.type and t.title is not distinct from a.title and t.created_by is not distinct from a.created_by
   and t.wallet_name is not distinct from a.wallet_name
   and t.card_reference_date is not distinct from a.card_reference_date
   order by t.due_date,t.id limit 500;
 else raise exception 'Escopo de exclusão inválido';
 end if;
end $$;
revoke all on function public.phase18_candidates(uuid,text,text) from public,anon,authenticated;

create or replace function public.phase18_preview_delete(p_group uuid,p_id text,p_mode text)
returns setof public.transactions language plpgsql security definer set search_path='' as $$
begin
 if public.phase15_role(p_group)<>'admin' then raise exception 'Somente administrador pode excluir'; end if;
 return query select * from public.phase18_candidates(p_group,p_id,p_mode);
end $$;

-- Revalida IDs, revisões, status e escopo dentro da mesma transação.
create or replace function public.phase18_delete(p_group uuid,p_id text,p_mode text,p_expected jsonb)
returns integer language plpgsql security definer set search_path='' as $$
declare n integer; matched integer; candidates integer; affected integer;
begin
 if public.phase15_role(p_group)<>'admin' then raise exception 'Somente administrador pode excluir'; end if;
 if p_expected is null or jsonb_typeof(p_expected)<>'array' then raise exception 'Seleção inválida'; end if;
 n:=jsonb_array_length(p_expected);
 if n<1 or n>500 or p_mode is null or p_mode not in ('single','future','all','legacy') then raise exception 'Seleção inválida'; end if;
 if (select count(distinct e.id) from jsonb_to_recordset(p_expected) as e(id text,revision bigint))<>n then raise exception 'IDs inválidos'; end if;
 perform pg_advisory_xact_lock(hashtextextended(p_group::text,15));
 -- Bloqueia os registros escolhidos antes da verificação de revisão.
 perform 1 from public.transactions t where t.financial_group_id=p_group
 and t.id::text in (select e.id from jsonb_to_recordset(p_expected) as e(id text,revision bigint)) order by t.id for update;
 select count(*) into candidates from public.phase18_candidates(p_group,p_id,p_mode);
 select count(*) into matched from public.phase18_candidates(p_group,p_id,p_mode) t
 join jsonb_to_recordset(p_expected) as e(id text,revision bigint) on t.id::text=e.id and t.edit_revision=e.revision;
 if matched<>n or (p_mode<>'legacy' and candidates<>n) then raise exception 'Parcelas alteradas. Revise a seleção antes de excluir'; end if;
 delete from public.transactions t using jsonb_to_recordset(p_expected) as e(id text,revision bigint)
 where t.financial_group_id=p_group and t.id::text=e.id and t.edit_revision=e.revision
 and (p_mode='single' or t.status='pending');
 get diagnostics affected=row_count;
 if affected<>n then raise exception 'Exclusão cancelada: os registros mudaram'; end if;
 return affected;
end $$;

-- Alertas globais pela data de São Paulo; previsão referente ao mês escolhido.
-- Não cria transações nem executa automações. Usa o critério contábil due_date.
create or replace function public.phase18_overview(p_group uuid,p_before date)
returns jsonb language plpgsql stable security invoker set search_path='' as $$
declare d date; start_month date; result jsonb;
begin
 if auth.uid() is null or p_group is null or not coalesce(public.is_member_of(p_group),false)
 or p_before is null or p_before not between date '2020-02-01' and date '2101-01-01'
 or extract(day from p_before)<>1 then raise exception 'Grupo ou período inválido'; end if;
 d:=(now() at time zone 'America/Sao_Paulo')::date;
 start_month:=(p_before-interval '1 month')::date;
 select jsonb_build_object(
 'today',d,'before',p_before,
 'paid_balance',coalesce(sum(case when t.status='paid' and t.due_date<p_before then case when t.type='income' then t.amount else -t.amount end else 0 end),0),
 'pending_income',coalesce(sum(t.amount) filter(where t.status='pending' and t.type='income' and t.due_date<p_before),0),
 'pending_expense',coalesce(sum(t.amount) filter(where t.status='pending' and t.type='expense' and t.due_date<p_before),0),
 'prior_pending_income',coalesce(sum(t.amount) filter(where t.status='pending' and t.type='income' and t.due_date<start_month),0),
 'prior_pending_expense',coalesce(sum(t.amount) filter(where t.status='pending' and t.type='expense' and t.due_date<start_month),0),
 'overdue_count',count(*) filter(where t.status='pending' and t.type='expense' and t.due_date<d),
 'overdue_amount',coalesce(sum(t.amount) filter(where t.status='pending' and t.type='expense' and t.due_date<d),0),
 'upcoming_count',count(*) filter(where t.status='pending' and t.type='expense' and t.due_date between d and d+3),
 'upcoming_amount',coalesce(sum(t.amount) filter(where t.status='pending' and t.type='expense' and t.due_date between d and d+3),0),
 'auto_count',count(*) filter(where t.status='pending' and t.type='expense' and t.auto_debit=true and t.due_date between d and d+3),
 'alerts',coalesce((select jsonb_agg(to_jsonb(a) order by a.due_date,a.id) from (
  select x.id,x.title,x.due_date,x.amount,x.wallet_name,x.auto_debit
  from public.transactions x where x.financial_group_id=p_group and x.type='expense' and x.status='pending' and x.due_date<=d+3
  order by x.due_date,x.id limit 50
 ) a),'[]'::jsonb)) into result
 from public.transactions t where t.financial_group_id=p_group and t.type in ('income','expense');
 return result;
end $$;
revoke all on function public.phase18_preview_delete(uuid,text,text),public.phase18_delete(uuid,text,text,jsonb),public.phase18_overview(uuid,date) from public,anon,authenticated;
grant execute on function public.phase18_preview_delete(uuid,text,text),public.phase18_delete(uuid,text,text,jsonb),public.phase18_overview(uuid,date) to authenticated;
notify pgrst,'reload schema';
commit;
select column_name,data_type from information_schema.columns where table_schema='public' and table_name='transactions' and column_name='installment_series_id';
