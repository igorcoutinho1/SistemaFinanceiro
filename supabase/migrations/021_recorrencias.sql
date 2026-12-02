-- Fase 21: despesas recorrentes. Execute depois das fases 15–20.
begin;
create table if not exists public.recurring_expenses(
 id uuid primary key default gen_random_uuid(),
 financial_group_id uuid not null,
 title text not null check(char_length(btrim(title)) between 1 and 160),
 category_name text not null check(char_length(btrim(category_name)) between 1 and 100),
 amount numeric(14,2) not null check(amount>0 and amount<=1000000000),
 wallet_name text not null check(wallet_name in ('Conta Principal','Vale Alimentação')),
 frequency text not null check(frequency in ('weekly','monthly','bimonthly','quarterly','semiannual','annual')),
 first_due date not null check(first_due between date '2000-01-01' and date '2100-12-31'),
 end_date date check(end_date>=first_due and end_date<=date '2100-12-31'),
 auto_debit boolean not null default false,
 state text not null default 'active' check(state in ('active','paused','ended')),
 next_index integer not null default 0 check(next_index between 0 and 6000),
 revision bigint not null default 0,
 created_by uuid references auth.users(id) on delete set null,
 created_by_name text,
 created_at timestamptz not null default now(),
 updated_at timestamptz not null default now(),
 unique(id,financial_group_id)
);
create index if not exists phase21_rules_group on public.recurring_expenses(financial_group_id,state);
alter table public.recurring_expenses enable row level security;
revoke all on public.recurring_expenses from public,anon,authenticated;
grant select on public.recurring_expenses to authenticated;
drop policy if exists phase21_read on public.recurring_expenses;
create policy phase21_read on public.recurring_expenses for select to authenticated using(public.is_member_of(financial_group_id));

alter table public.transactions add column if not exists recurrence_id uuid;
alter table public.transactions add column if not exists recurrence_date date;
do $$begin
 if not exists(select 1 from pg_constraint where conrelid='public.transactions'::regclass and conname='phase21_recurrence_pair') then
 alter table public.transactions add constraint phase21_recurrence_pair check((recurrence_id is null)=(recurrence_date is null));
 end if;
 if not exists(select 1 from pg_constraint where conrelid='public.transactions'::regclass and conname='phase21_recurrence_fk') then
 alter table public.transactions add constraint phase21_recurrence_fk foreign key(recurrence_id,financial_group_id) references public.recurring_expenses(id,financial_group_id);
 end if;
end $$;
create unique index if not exists phase21_unique_occurrence on public.transactions(recurrence_id,recurrence_date) where recurrence_id is not null;
create index if not exists phase21_auto_due on public.transactions(due_date,id) where recurrence_id is not null and auto_debit and status='pending';

-- Vínculo e data original são imutáveis; a data de vencimento individual continua editável.
create or replace function public.phase21_guard()
returns trigger language plpgsql security invoker set search_path='' as $$
begin
 if tg_op='INSERT' then
  if new.recurrence_id is not null and current_user in ('authenticated','anon') then raise exception 'Use o cadastro de recorrências';end if;
 else
  if new.recurrence_id is distinct from old.recurrence_id or new.recurrence_date is distinct from old.recurrence_date then raise exception 'Vínculo de recorrência imutável';end if;
 end if;
 if new.recurrence_id is not null and (new.type is distinct from 'expense' or new.wallet_name is null or new.wallet_name not in ('Conta Principal','Vale Alimentação') or new.card_id is not null or new.card_reference_date is not null or new.installment_series_id is not null or new.installment_info is not null) then raise exception 'Recorrência não pode ser convertida em parcela, receita ou cartão';end if;
 return new;
end $$;
drop trigger if exists phase21_guard on public.transactions;
create trigger phase21_guard before insert or update on public.transactions for each row execute function public.phase21_guard();

-- A âncora original evita deslocar dia 31 para dia 28 nos meses seguintes.
create or replace function public.phase21_date(p_first date,p_frequency text,p_index integer)
returns date language sql immutable strict set search_path='' as $$
 select case p_frequency when 'weekly' then p_first+7*p_index
 else (p_first+make_interval(months=>p_index*(case p_frequency when 'monthly' then 1 when 'bimonthly' then 2 when 'quarterly' then 3 when 'semiannual' then 6 when 'annual' then 12 end)))::date end
$$;

-- Cursor persiste mesmo se uma ocorrência for excluída: não recriar o lançamento.
-- Chamado somente por RPCs internas/cron; trava a regra enquanto gera.
create or replace function public.phase21_generate(p_id uuid)
returns integer language plpgsql security definer set search_path='' as $$
declare r public.recurring_expenses%rowtype; d date; today date; n integer:=0; inserted integer; idx integer; s text; attempts integer:=0;
begin
 today:=(now() at time zone 'America/Sao_Paulo')::date;
 select * into r from public.recurring_expenses where id=p_id for update;
 if not found or r.state<>'active' then return 0;end if;
 idx:=r.next_index;s:=r.state;
 loop
  d:=public.phase21_date(r.first_due,r.frequency,idx);
  if d>date '2100-12-31' or (r.end_date is not null and d>r.end_date) then s:='ended';exit;end if;
  exit when d>today+45 or attempts>=120;
  insert into public.transactions(financial_group_id,type,status,due_date,amount,title,category_name,wallet_name,auto_debit,created_by,created_by_name,recurrence_id,recurrence_date)
  values(r.financial_group_id,'expense','pending',d,r.amount,r.title,r.category_name,r.wallet_name,r.auto_debit,r.created_by,r.created_by_name,r.id,d)
  on conflict(recurrence_id,recurrence_date) where recurrence_id is not null do nothing;
  get diagnostics inserted=row_count;n:=n+inserted;idx:=idx+1;attempts:=attempts+1;
 end loop;
 if idx<>r.next_index or s<>r.state then
  update public.recurring_expenses set next_index=idx,state=s,revision=revision+1,updated_at=now() where id=r.id;
 end if;
 return n;
end $$;

-- Administrador cria/edita; membros consultam. Agenda não muda depois de criada.
create or replace function public.phase21_save(p_group uuid,p_id uuid,p_revision bigint,p_title text,p_category text,p_amount numeric,p_wallet text,p_frequency text,p_first date,p_end date,p_auto boolean,p_update_future boolean)
returns uuid language plpgsql security definer set search_path='' as $$
declare r public.recurring_expenses%rowtype; today date; label text;
begin
 if public.phase15_role(p_group)<>'admin' then raise exception 'Somente administrador gerencia recorrências';end if;
 today:=(now() at time zone 'America/Sao_Paulo')::date;
 if p_id is null or p_title is null or char_length(btrim(p_title)) not between 1 and 160 or p_category is null or char_length(btrim(p_category)) not between 1 and 100
 or p_amount is null or p_amount<=0 or p_amount>1000000000 or round(p_amount,2)<>p_amount
 or p_wallet is null or p_wallet not in ('Conta Principal','Vale Alimentação') or p_auto is null or p_update_future is null then raise exception 'Dados da despesa inválidos';end if;
 select * into r from public.recurring_expenses where id=p_id for update;
 if found then
  if r.financial_group_id<>p_group then raise exception 'Recorrência inválida';end if;
  -- Repetição de criação com mesmo UUID não gera nova regra.
  if p_revision is null then
   if r.created_by=auth.uid() and r.title=btrim(p_title) and r.category_name=btrim(p_category) and r.amount=p_amount and r.wallet_name=p_wallet and r.frequency=p_frequency and r.first_due=p_first and r.end_date is not distinct from p_end and r.auto_debit=p_auto then return r.id;end if;
   raise exception 'Identificador já utilizado';
  end if;
  if r.revision is distinct from p_revision then raise exception 'Recorrência alterada. Atualize a lista e tente novamente';end if;
  if r.state='ended' then raise exception 'Recorrência encerrada';end if;
  if r.frequency is distinct from p_frequency or r.first_due is distinct from p_first or r.end_date is distinct from p_end then raise exception 'Para mudar a agenda, encerre a regra e crie outra';end if;
  update public.recurring_expenses set title=btrim(p_title),category_name=btrim(p_category),amount=p_amount,wallet_name=p_wallet,auto_debit=p_auto,revision=revision+1,updated_at=now() where id=r.id;
  if p_update_future then
   update public.transactions set title=btrim(p_title),category_name=btrim(p_category),amount=p_amount,wallet_name=p_wallet,auto_debit=p_auto
   where financial_group_id=p_group and recurrence_id=r.id and status='pending' and due_date>=today;
  end if;
 else
  if p_revision is not null then raise exception 'Recorrência não encontrada';end if;
  if p_frequency is null or p_frequency not in ('weekly','monthly','bimonthly','quarterly','semiannual','annual') or p_first is null or p_first<today or p_first>date '2100-12-31' or (p_end is not null and (p_end<p_first or p_end>date '2100-12-31')) then raise exception 'Agenda inválida: início a partir de hoje';end if;
  select member_label into label from public.memberships where financial_group_id=p_group and user_id=auth.uid() limit 1;
  insert into public.recurring_expenses(id,financial_group_id,title,category_name,amount,wallet_name,frequency,first_due,end_date,auto_debit,created_by,created_by_name)
  values(p_id,p_group,btrim(p_title),btrim(p_category),p_amount,p_wallet,p_frequency,p_first,p_end,p_auto,auth.uid(),coalesce(nullif(btrim(label),''),'Recorrência familiar'));
 end if;
 perform public.phase21_generate(p_id);return p_id;
end $$;

-- Pausa preserva lançamentos existentes; retomada pula datas não geradas do período passado.
-- Encerramento pode excluir somente pendentes com vencimento a partir de hoje.
create or replace function public.phase21_state(p_group uuid,p_id uuid,p_revision bigint,p_action text,p_remove_future boolean)
returns integer language plpgsql security definer set search_path='' as $$
declare r public.recurring_expenses%rowtype; today date; idx integer;n integer:=0;
begin
 if public.phase15_role(p_group)<>'admin' then raise exception 'Somente administrador gerencia recorrências';end if;
 today:=(now() at time zone 'America/Sao_Paulo')::date;
 select * into r from public.recurring_expenses where id=p_id and financial_group_id=p_group for update;
 if not found or r.revision is distinct from p_revision then raise exception 'Recorrência alterada. Atualize a lista';end if;
 if p_action='pause' and r.state='active' then
  update public.recurring_expenses set state='paused',revision=revision+1,updated_at=now() where id=r.id;
 elsif p_action='resume' and r.state='paused' then
  idx:=r.next_index;
  while public.phase21_date(r.first_due,r.frequency,idx)<today loop idx:=idx+1;end loop;
  update public.recurring_expenses set state='active',next_index=idx,revision=revision+1,updated_at=now() where id=r.id;
  perform public.phase21_generate(r.id);
 elsif p_action='end' then
  if r.state<>'ended' then update public.recurring_expenses set state='ended',revision=revision+1,updated_at=now() where id=r.id;end if;
  if coalesce(p_remove_future,false) then
   delete from public.transactions where financial_group_id=p_group and recurrence_id=r.id and status='pending' and due_date>=today;
   get diagnostics n=row_count;
  end if;
 else raise exception 'Ação inválida para esta situação';end if;
 return n;
end $$;

-- Cron: lotes limitados, sem dependência de sessão aberta.
create or replace function public.phase21_run()
returns jsonb language plpgsql security definer set search_path='' as $$
declare x record; generated integer:=0; paid integer:=0;today date;
begin
 if not pg_try_advisory_xact_lock(210021) then return jsonb_build_object('busy',true);end if;
 today:=(now() at time zone 'America/Sao_Paulo')::date;
 for x in select id from public.recurring_expenses where state='active' and public.phase21_date(first_due,frequency,next_index)<=today+45 order by id limit 100 for update skip locked loop
  generated:=generated+public.phase21_generate(x.id);
 end loop;
 with due as (select id from public.transactions where recurrence_id is not null and status='pending' and auto_debit and due_date<=today order by due_date,id limit 250 for update skip locked)
 update public.transactions t set status='paid' from due where t.id=due.id and t.status='pending';
 get diagnostics paid=row_count;
 return jsonb_build_object('generated',generated,'auto_paid',paid);
end $$;
revoke all on function public.phase21_date(date,text,integer),public.phase21_generate(uuid),public.phase21_run(),public.phase21_guard() from public,anon,authenticated;
revoke all on function public.phase21_save(uuid,uuid,bigint,text,text,numeric,text,text,date,date,boolean,boolean),public.phase21_state(uuid,uuid,bigint,text,boolean) from public,anon,authenticated;
grant execute on function public.phase21_save(uuid,uuid,bigint,text,text,numeric,text,text,date,date,boolean,boolean),public.phase21_state(uuid,uuid,bigint,text,boolean) to authenticated;
drop trigger if exists phase19_audit on public.recurring_expenses;
create trigger phase19_audit after insert or update or delete on public.recurring_expenses for each row execute function public.phase19_audit_trigger();
create or replace function public.phase19_backup(p_group uuid)
returns jsonb language plpgsql stable security definer set search_path='' as $$
declare result jsonb;
begin
 if auth.uid() is null or p_group is null or not exists(select 1 from public.memberships where financial_group_id=p_group and user_id=auth.uid() and role='admin') then raise exception 'Somente administrador exporta o backup'; end if;
 select jsonb_build_object('format','erp-familiar','schema_version',21,'generated_at',now(),'financial_group_id',p_group,'tables',jsonb_build_object(
 'transactions',coalesce((select jsonb_agg(to_jsonb(t) order by t.due_date,t.id) from public.transactions t where t.financial_group_id=p_group),'[]'::jsonb),
 'memberships',coalesce((select jsonb_agg(to_jsonb(t) order by t.user_id) from public.memberships t where t.financial_group_id=p_group),'[]'::jsonb),
 'family_invites',coalesce((select jsonb_agg(to_jsonb(t)-'invite_code' order by t.id) from public.family_invites t where t.financial_group_id=p_group),'[]'::jsonb),
 'category_budgets',coalesce((select jsonb_agg(to_jsonb(t) order by t.id) from public.category_budgets t where t.financial_group_id=p_group),'[]'::jsonb),
 'card_settings',coalesce((select jsonb_agg(to_jsonb(t)) from public.card_settings t where t.financial_group_id=p_group),'[]'::jsonb),
 'credit_cards',coalesce((select jsonb_agg(to_jsonb(t) order by t.id) from public.credit_cards t where t.financial_group_id=p_group),'[]'::jsonb),
 'wallet_movements',coalesce((select jsonb_agg(to_jsonb(t) order by t.movement_date,t.id) from public.wallet_movements t where t.financial_group_id=p_group),'[]'::jsonb),
 'savings_goals',coalesce((select jsonb_agg(to_jsonb(t) order by t.id) from public.savings_goals t where t.financial_group_id=p_group),'[]'::jsonb),
 'savings_movements',coalesce((select jsonb_agg(to_jsonb(t) order by t.movement_date,t.id) from public.savings_movements t where t.financial_group_id=p_group),'[]'::jsonb),
 'recurring_expenses',coalesce((select jsonb_agg(to_jsonb(t) order by t.id) from public.recurring_expenses t where t.financial_group_id=p_group),'[]'::jsonb),
 'audit_log',coalesce((select jsonb_agg(to_jsonb(t) order by t.id) from public.audit_log t where t.financial_group_id=p_group),'[]'::jsonb)
 ),'limitations',jsonb_build_array('Arquivos do Storage não incluídos; referências preservadas','Contas de autenticação e segredos de convite não incluídos','Preferências pessoais de auth.user_metadata não incluídas','Preferências pessoais e notificações da fase 20 não incluídas','Sem restauração automática')) into result;
 return result;
end $$;
revoke all on function public.phase19_backup(uuid) from public,anon,authenticated;
grant execute on function public.phase19_backup(uuid) to authenticated;

do $$begin
 if not exists(select 1 from pg_publication_tables where pubname='supabase_realtime' and schemaname='public' and tablename='recurring_expenses') then alter publication supabase_realtime add table public.recurring_expenses;end if;
end $$;
notify pgrst,'reload schema';
commit;
select tablename,rowsecurity from pg_tables where schemaname='public' and tablename='recurring_expenses';
