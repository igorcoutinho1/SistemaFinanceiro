-- Fase 17: execute após 015 e 016. Migração aditiva.
begin;
create table if not exists public.savings_goals (
 id uuid primary key,
 financial_group_id uuid not null,
 title text not null check(char_length(btrim(title)) between 1 and 100),
 target_amount numeric(14,2) not null check(target_amount>0 and target_amount<=1000000000),
 target_date date,
 balance numeric(14,2) not null default 0 check(balance>=0),
 archived boolean not null default false,
 revision bigint not null default 0,
 created_by uuid not null,
 created_at timestamptz not null default now(),
 updated_at timestamptz not null default now(),
 unique(financial_group_id,id), check(not archived or balance=0)
);
create table if not exists public.savings_movements (
 id uuid primary key,
 financial_group_id uuid not null,
 goal_id uuid not null,
 kind text not null check(kind in ('deposit','withdrawal')),
 wallet_name text not null check(wallet_name in ('Conta Principal','Reserva')),
 amount numeric(14,2) not null check(amount>0 and amount<=1000000000),
 movement_date date not null,
 created_by uuid not null,
 created_at timestamptz not null default now(),
 foreign key(financial_group_id,goal_id) references public.savings_goals(financial_group_id,id)
);
create index if not exists phase17_goals_group on public.savings_goals(financial_group_id,archived,id);
create index if not exists phase17_movements_group_date on public.savings_movements(financial_group_id,movement_date,id);
alter table public.savings_goals enable row level security;
alter table public.savings_movements enable row level security;
revoke all on public.savings_goals,public.savings_movements from public,anon,authenticated;
grant select on public.savings_goals,public.savings_movements to authenticated;
drop policy if exists phase17_goals_read on public.savings_goals;
create policy phase17_goals_read on public.savings_goals for select to authenticated using(auth.uid() is not null and public.is_member_of(financial_group_id));
drop policy if exists phase17_movements_read on public.savings_movements;
create policy phase17_movements_read on public.savings_movements for select to authenticated using(auth.uid() is not null and public.is_member_of(financial_group_id));

create or replace function public.phase17_save_goal(p_group uuid,p_id uuid,p_revision bigint,p_title text,p_target numeric,p_date date)
returns uuid language plpgsql security definer set search_path='' as $$
declare g public.savings_goals%rowtype;
begin
 if public.phase15_role(p_group)<>'admin' then raise exception 'Somente administrador gerencia metas'; end if;
 if p_id is null or p_title is null or char_length(btrim(p_title)) not between 1 and 100
 or p_target is null or not(p_target>0 and p_target<=1000000000) or p_target<>round(p_target,2)
 or (p_date is not null and p_date not between date '2020-01-01' and date '2100-12-31') then raise exception 'Meta inválida'; end if;
 perform pg_advisory_xact_lock(hashtextextended(p_group::text,15));
 select * into g from public.savings_goals where id=p_id and financial_group_id=p_group for update;
 if not found then
  if p_revision is not null then raise exception 'Meta não encontrada'; end if;
  insert into public.savings_goals(id,financial_group_id,title,target_amount,target_date,created_by) values(p_id,p_group,btrim(p_title),p_target,p_date,auth.uid());
 elsif p_revision is null then
  if g.created_by=auth.uid() and g.title=btrim(p_title) and g.target_amount=p_target and g.target_date is not distinct from p_date and not g.archived then return g.id; end if;
  raise exception 'Identificador já utilizado';
 else
  if g.archived or g.revision is distinct from p_revision then raise exception 'Meta alterada. Atualize e tente novamente'; end if;
  update public.savings_goals set title=btrim(p_title),target_amount=p_target,target_date=p_date,revision=revision+1,updated_at=now() where id=p_id;
 end if;
 return p_id;
end $$;
create or replace function public.phase17_archive(p_group uuid,p_id uuid,p_revision bigint,p_archived boolean)
returns void language plpgsql security definer set search_path='' as $$
declare g public.savings_goals%rowtype;
begin
 if public.phase15_role(p_group)<>'admin' then raise exception 'Somente administrador arquiva metas'; end if;
 if p_archived is null or p_revision is null then raise exception 'Dados inválidos'; end if;
 perform pg_advisory_xact_lock(hashtextextended(p_group::text,15));
 select * into g from public.savings_goals where id=p_id and financial_group_id=p_group for update;
 if not found or g.revision is distinct from p_revision then raise exception 'Meta alterada ou não encontrada. Atualize'; end if;
 if p_archived and g.balance<>0 then raise exception 'Resgate o saldo antes de arquivar'; end if;
 update public.savings_goals set archived=p_archived,revision=revision+1,updated_at=now() where id=p_id;
end $$;
create or replace function public.phase17_wallet_balance(p_group uuid,p_wallet text,p_date date)
returns numeric language sql stable security invoker set search_path='' as $$
 select coalesce((select sum(case when t.type='income' then t.amount else -t.amount end)
 from public.transactions t where t.financial_group_id=p_group and t.status='paid' and t.due_date<=p_date
 and coalesce(t.wallet_name,'Conta Principal')=p_wallet and t.type in ('income','expense')),0)
 +coalesce((select sum(case when w.destination_wallet=p_wallet then w.amount else 0 end-case when w.source_wallet=p_wallet then w.amount else 0 end)
 from public.wallet_movements w where w.financial_group_id=p_group and w.movement_date<=p_date),0)
 +coalesce((select sum(case when m.kind='withdrawal' then m.amount else -m.amount end)
 from public.savings_movements m where m.financial_group_id=p_group and m.wallet_name=p_wallet and m.movement_date<=p_date),0);
$$;
revoke all on function public.phase17_wallet_balance(uuid,text,date) from public,anon,authenticated;
create or replace function public.phase17_move(p_group uuid,p_id uuid,p_goal uuid,p_kind text,p_wallet text,p_amount numeric)
returns uuid language plpgsql security definer set search_path='' as $$
declare g public.savings_goals%rowtype; m public.savings_movements%rowtype; d date; delta numeric;
begin
 perform public.phase15_role(p_group);
 if p_id is null or p_goal is null or p_kind is null or p_kind not in ('deposit','withdrawal')
 or p_wallet is null or p_wallet not in ('Conta Principal','Reserva')
 or p_amount is null or not(p_amount>0 and p_amount<=1000000000) or p_amount<>round(p_amount,2) then raise exception 'Movimentação inválida'; end if;
 d:=(now() at time zone 'America/Sao_Paulo')::date;
 perform pg_advisory_xact_lock(hashtextextended(p_group::text,15));
 select * into m from public.savings_movements where id=p_id;
 if found then
  if m.financial_group_id=p_group and m.goal_id=p_goal and m.created_by=auth.uid() and m.kind=p_kind and m.wallet_name=p_wallet and m.amount=p_amount then return m.id; end if;
  raise exception 'Identificador de operação já utilizado';
 end if;
 select * into g from public.savings_goals where financial_group_id=p_group and id=p_goal for update;
 if not found or g.archived then raise exception 'Caixinha indisponível'; end if;
 if p_kind='deposit' then
  if public.phase17_wallet_balance(p_group,p_wallet,d)<p_amount then raise exception 'Saldo insuficiente na carteira de origem'; end if;
  delta:=p_amount;
 else
  if g.balance<p_amount then raise exception 'Saldo insuficiente na caixinha'; end if;
  delta:=-p_amount;
 end if;
 insert into public.savings_movements(id,financial_group_id,goal_id,kind,wallet_name,amount,movement_date,created_by)
 values(p_id,p_group,p_goal,p_kind,p_wallet,p_amount,d,auth.uid());
 update public.savings_goals set balance=balance+delta,revision=revision+1,updated_at=now() where id=p_goal;
 return p_id;
end $$;
create or replace function public.phase17_wallet_totals(p_group uuid,p_before date)
returns table(wallet_name text,delta numeric) language plpgsql stable security invoker set search_path='' as $$
begin
 if auth.uid() is null or p_group is null or not coalesce(public.is_member_of(p_group),false) or p_before is null then raise exception 'Grupo não autorizado'; end if;
 return query select m.wallet_name,sum(case when m.kind='withdrawal' then m.amount else -m.amount end)
 from public.savings_movements m where m.financial_group_id=p_group and m.movement_date<p_before group by m.wallet_name;
end $$;
create or replace function public.phase17_snapshot(p_group uuid)
returns jsonb language plpgsql stable security definer set search_path='' as $$
declare d date; result jsonb;
begin
 if auth.uid() is null or p_group is null or not exists(select 1 from public.memberships where financial_group_id=p_group and user_id=auth.uid() and role in ('admin','member')) then raise exception 'Grupo não autorizado'; end if;
 d:=(now() at time zone 'America/Sao_Paulo')::date;
 select jsonb_build_object('goals',coalesce((select jsonb_agg(to_jsonb(g) order by g.archived,g.created_at,g.id) from public.savings_goals g where g.financial_group_id=p_group),'[]'::jsonb),
 'wallets',jsonb_build_object('Conta Principal',public.phase17_wallet_balance(p_group,'Conta Principal',d),'Reserva',public.phase17_wallet_balance(p_group,'Reserva',d)),'today',d) into result;
 return result;
end $$;
revoke all on function public.phase17_save_goal(uuid,uuid,bigint,text,numeric,date),public.phase17_archive(uuid,uuid,bigint,boolean),public.phase17_move(uuid,uuid,uuid,text,text,numeric),public.phase17_wallet_totals(uuid,date),public.phase17_snapshot(uuid) from public,anon,authenticated;
grant execute on function public.phase17_save_goal(uuid,uuid,bigint,text,numeric,date),public.phase17_archive(uuid,uuid,bigint,boolean),public.phase17_move(uuid,uuid,uuid,text,text,numeric),public.phase17_wallet_totals(uuid,date),public.phase17_snapshot(uuid) to authenticated;
do $$
declare t text;
begin
 foreach t in array array['savings_goals','savings_movements'] loop
 if not exists(select 1 from pg_publication_tables where pubname='supabase_realtime' and schemaname='public' and tablename=t) then
 execute format('alter publication supabase_realtime add table public.%I',t);
 end if;
 end loop;
end $$;
notify pgrst,'reload schema';
commit;
select tablename,rowsecurity from pg_tables where schemaname='public' and tablename in ('savings_goals','savings_movements') order by tablename;
