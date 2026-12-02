-- Fase 26: execute depois da Fase 24. Mantém RLS e exclusões diretas existentes.
begin;
alter table public.transactions add column if not exists admin_delete_locked boolean not null default false;
create index if not exists phase26_audit_transaction on public.audit_log(financial_group_id,record_id) where table_name='transactions';
-- Proteção conservadora de registros antigos. Histórico anterior à auditoria pode ser incompleto.
-- A atualização gera auditoria de sistema e nova revisão apenas para registros protegidos.
update public.transactions t set admin_delete_locked=true
where not t.admin_delete_locked and (
 t.created_by is null or exists(select 1 from public.memberships m where m.financial_group_id=t.financial_group_id and m.user_id=t.created_by and m.role='admin')
 or exists(select 1 from public.audit_log a where a.financial_group_id=t.financial_group_id and a.table_name='transactions' and a.record_id=t.id::text and a.operation in ('INSERT','UPDATE') and a.actor_id is distinct from t.created_by)
 or t.edit_revision>(select count(*) from public.audit_log a where a.financial_group_id=t.financial_group_id and a.table_name='transactions' and a.record_id=t.id::text and a.operation='UPDATE')
);
-- Permissão compartilhada pelo preview, exclusão e trigger. Não exposta como RPC.
create or replace function public.phase26_allowed(t public.transactions,r text)
returns boolean language sql stable security invoker set search_path='' as $$
 select case
 when (t).card_reference_date is not null and (t).status='paid' then false
 when r='admin' then true
 when r='member' then coalesce((t).created_by=auth.uid() and not (t).admin_delete_locked and (t).recurrence_id is null
 and not ((t).type='income' and (coalesce((t).title,'') in ('Salário Mensal Automático','VA Automático') or coalesce((t).title,'') like 'Salário Automático - %' or coalesce((t).title,'') like 'VA Automático - %')),false)
 else false end
$$;
revoke all on function public.phase26_allowed(public.transactions,text) from public,anon,authenticated;
-- O proprietário da função pode consultar memberships sem depender de políticas de leitura de membros.
-- Não confia em valores do cliente para autor ou trava; a trava nunca é removida.
create or replace function public.phase26_guard()
returns trigger language plpgsql security definer set search_path='' as $$
declare r text; actor uuid:=auth.uid();
begin
 if tg_op='DELETE' then
  if actor is not null then
   r:=public.phase15_role(old.financial_group_id);
   if not public.phase26_allowed(old,r) then raise exception 'Exclusão não autorizada: lançamento protegido';end if;
  end if;
  return old;
 end if;
 if tg_op='INSERT' then
  if actor is not null then
   r:=public.phase15_role(new.financial_group_id);
   if new.recurrence_id is null and new.created_by is distinct from actor then raise exception 'Autor do lançamento deve ser o usuário autenticado';end if;
  end if;
  new.admin_delete_locked:=actor is null or r='admin' or new.recurrence_id is not null;
  return new;
 end if;
 if actor is not null then
  r:=public.phase15_role(old.financial_group_id);
  if new.created_by is distinct from old.created_by or new.financial_group_id is distinct from old.financial_group_id then raise exception 'Autor e família são imutáveis';end if;
 end if;
 new.admin_delete_locked:=old.admin_delete_locked or (
  coalesce(r='admin',false) and (to_jsonb(new)-'admin_delete_locked'-'edit_revision') is distinct from (to_jsonb(old)-'admin_delete_locked'-'edit_revision')
 );
 return new;
end $$;
revoke all on function public.phase26_guard() from public,anon,authenticated;
drop trigger if exists phase26_guard on public.transactions;
create trigger phase26_guard before insert or update or delete on public.transactions for each row execute function public.phase26_guard();

-- Mantém escopos da Fase 18; membro só vê candidatos permitidos.
create or replace function public.phase26_candidates(p_group uuid,p_id text,p_mode text,r text)
returns setof public.transactions language plpgsql stable security invoker set search_path='' as $$
declare a public.transactions%rowtype;
begin
 select * into a from public.transactions where financial_group_id=p_group and id::text=p_id;
 if not found or not public.phase26_allowed(a,r) then raise exception 'Lançamento inexistente ou protegido contra exclusão';end if;
 return query select t.* from public.phase18_candidates(p_group,p_id,p_mode) t where public.phase26_allowed(t,r);
end $$;
revoke all on function public.phase26_candidates(uuid,text,text,text) from public,anon,authenticated;
create or replace function public.phase18_preview_delete(p_group uuid,p_id text,p_mode text)
returns setof public.transactions language plpgsql security definer set search_path='' as $$
declare r text;
begin
 r:=public.phase15_role(p_group);
 return query select * from public.phase26_candidates(p_group,p_id,p_mode,r);
end $$;

create or replace function public.phase18_delete(p_group uuid,p_id text,p_mode text,p_expected jsonb)
returns integer language plpgsql security definer set search_path='' as $$
declare n integer; matched integer; candidates integer; affected integer; r text;
begin
 r:=public.phase15_role(p_group);
 if p_expected is null or jsonb_typeof(p_expected)<>'array' then raise exception 'Seleção inválida'; end if;
 n:=jsonb_array_length(p_expected);
 if n<1 or n>500 or p_mode is null or p_mode not in ('single','future','all','legacy') then raise exception 'Seleção inválida'; end if;
 if (select count(distinct e.id) from jsonb_to_recordset(p_expected) as e(id text,revision bigint))<>n then raise exception 'IDs inválidos'; end if;
 perform pg_advisory_xact_lock(hashtextextended(p_group::text,15));
 -- Bloqueia os registros escolhidos antes da verificação de revisão.
 perform 1 from public.transactions t where t.financial_group_id=p_group
 and t.id::text in (select e.id from jsonb_to_recordset(p_expected) as e(id text,revision bigint)) order by t.id for update;
 select count(*) into candidates from public.phase26_candidates(p_group,p_id,p_mode,r);
 select count(*) into matched from public.phase26_candidates(p_group,p_id,p_mode,r) t
 join jsonb_to_recordset(p_expected) as e(id text,revision bigint) on t.id::text=e.id and t.edit_revision=e.revision;
 if matched<>n or (p_mode<>'legacy' and candidates<>n) then raise exception 'Parcelas alteradas. Revise a seleção antes de excluir'; end if;
 delete from public.transactions t using jsonb_to_recordset(p_expected) as e(id text,revision bigint)
 where t.financial_group_id=p_group and t.id::text=e.id and t.edit_revision=e.revision
 and (p_mode='single' or t.status='pending') and public.phase26_allowed(t,r);
 get diagnostics affected=row_count;
 if affected<>n then raise exception 'Exclusão cancelada: os registros mudaram'; end if;
 return affected;
end $$;
revoke all on function public.phase18_preview_delete(uuid,text,text),public.phase18_delete(uuid,text,text,jsonb) from public,anon,authenticated;
grant execute on function public.phase18_preview_delete(uuid,text,text),public.phase18_delete(uuid,text,text,jsonb) to authenticated;

-- Comparativo por autor do cadastro, não por pagador/beneficiário. Somente membros do grupo.
-- Um snapshot SQL, sem divulgar e-mails ou dados de autenticação.
create or replace function public.phase26_summary(p_group uuid,p_from date,p_before date)
returns jsonb language plpgsql security definer set search_path='' as $$
declare result jsonb;
begin
 perform public.phase15_role(p_group);
 if p_from is null or p_before is null or p_from<date '2000-01-01' or p_before>date '2101-01-01' or p_before<=p_from or p_before>p_from+interval '1 year' then raise exception 'Período inválido';end if;
 with scoped as (
  select t.created_by,t.created_by_name,t.type,t.status,t.amount,t.due_date,t.id
  from public.transactions t where t.financial_group_id=p_group and t.due_date>=p_from and t.due_date<p_before and t.type in ('income','expense') and t.status in ('paid','pending')
 ), totals as (
  select created_by,
  coalesce(sum(amount) filter(where type='income' and status='paid'),0) as paid_income,
  coalesce(sum(amount) filter(where type='expense' and status='paid'),0) as paid_expense,
  coalesce(sum(amount) filter(where type='income' and status='pending'),0) as pending_income,
  coalesce(sum(amount) filter(where type='expense' and status='pending'),0) as pending_expense,
  count(*) as count
  from scoped group by created_by
 ), names as (
  select distinct on(created_by) created_by,nullif(btrim(created_by_name),'') as label from scoped
  where created_by is not null and nullif(btrim(created_by_name),'') is not null order by created_by,due_date desc,id desc
 ), people as (
  select m.user_id as author_id,coalesce(nullif(btrim(m.member_label),''),n.label,'Integrante '||left(m.user_id::text,8)) as label,m.role::text as role
  from public.memberships m left join names n on n.created_by=m.user_id where m.financial_group_id=p_group
  union all
  select t.created_by,case when t.created_by is null then 'Sem autor identificado' else coalesce(n.label,'Autor '||left(t.created_by::text,8)) end,
  case when t.created_by is null then 'unknown' else 'former' end
  from totals t left join names n on n.created_by=t.created_by
  where not exists(select 1 from public.memberships m where m.financial_group_id=p_group and m.user_id=t.created_by)
 ), result_rows as (
  select p.author_id,p.label,p.role,coalesce(t.paid_income,0) paid_income,coalesce(t.paid_expense,0) paid_expense,coalesce(t.pending_income,0) pending_income,coalesce(t.pending_expense,0) pending_expense,coalesce(t.count,0) count
  from people p left join totals t on t.created_by is not distinct from p.author_id
 )
 select coalesce(jsonb_agg(to_jsonb(r) order by r.role,r.label,r.author_id),'[]'::jsonb) into result from result_rows r;
 return result;
end $$;
revoke all on function public.phase26_summary(uuid,date,date) from public,anon,authenticated;
grant execute on function public.phase26_summary(uuid,date,date) to authenticated;
notify pgrst,'reload schema';
commit;
select column_name,data_type from information_schema.columns where table_schema='public' and table_name='transactions' and column_name='admin_delete_locked';
