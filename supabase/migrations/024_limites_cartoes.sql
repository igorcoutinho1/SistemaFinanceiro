-- Fase 24, após Fase 21. Nenhuma compra ou fatura existente é alterada.
begin;
alter table public.credit_cards add column if not exists credit_limit numeric(14,2);
alter table public.credit_cards add column if not exists alert_percent integer not null default 80;
do $$begin
 if not exists(select 1 from pg_constraint where conrelid='public.credit_cards'::regclass and conname='phase24_limit_check') then
 alter table public.credit_cards add constraint phase24_limit_check check(credit_limit is null or credit_limit>0 and credit_limit<=1000000000);end if;
 if not exists(select 1 from pg_constraint where conrelid='public.credit_cards'::regclass and conname='phase24_alert_check') then
 alter table public.credit_cards add constraint phase24_alert_check check(alert_percent between 1 and 100);end if;
end $$;
create index if not exists phase24_pending_card on public.transactions(financial_group_id,card_id,due_date) where card_id is not null and type='expense' and status='pending';
create or replace function public.phase24_save_card(p_group uuid,p_id uuid,p_revision bigint,p_bank text,p_name text,p_close integer,p_due integer,p_active boolean,p_limit numeric,p_alert integer)
returns uuid language plpgsql security definer set search_path='' as $$
declare c public.credit_cards%rowtype;
begin
 if public.phase15_role(p_group)<>'admin' then raise exception 'Somente administrador gerencia cartões'; end if;
 if p_id is null or p_bank is null or char_length(btrim(p_bank)) not between 1 and 80 or p_name is null or char_length(btrim(p_name)) not between 1 and 80
 or p_close is null or p_close not between 1 and 31 or p_due is null or p_due not between 1 and 31 or p_active is null then raise exception 'Dados do cartão inválidos'; end if;
 if (p_limit is not null and (p_limit<=0 or p_limit>1000000000 or round(p_limit,2)<>p_limit)) or p_alert is null or p_alert not between 1 and 100 then raise exception 'Limite ou alerta inválido';end if;
 perform pg_advisory_xact_lock(hashtextextended(p_group::text,15));
 select * into c from public.credit_cards where financial_group_id=p_group and id=p_id for update;
 if not found then
  if p_revision is not null then raise exception 'Cartão não encontrado'; end if;
  insert into public.credit_cards(id,financial_group_id,bank_name,card_name,closing_day,due_day,active,created_by,credit_limit,alert_percent) values(p_id,p_group,btrim(p_bank),btrim(p_name),p_close,p_due,p_active,auth.uid(),p_limit,p_alert);
 elsif p_revision is null then
  if c.created_by=auth.uid() and c.bank_name=btrim(p_bank) and c.card_name=btrim(p_name) and c.closing_day=p_close and c.due_day=p_due and c.active=p_active and c.credit_limit is not distinct from p_limit and c.alert_percent=p_alert then return c.id; end if;
  raise exception 'Identificador já utilizado';
 else
  if c.revision is distinct from p_revision then raise exception 'Cartão alterado. Atualize o cadastro'; end if;
  update public.credit_cards set bank_name=btrim(p_bank),card_name=btrim(p_name),closing_day=p_close,due_day=p_due,active=p_active,credit_limit=p_limit,alert_percent=p_alert,revision=revision+1,updated_at=now() where id=p_id;
 end if;
 return p_id;
end $$;
revoke all on function public.phase24_save_card(uuid,uuid,bigint,text,text,integer,integer,boolean,numeric,integer) from public,anon,authenticated;
grant execute on function public.phase24_save_card(uuid,uuid,bigint,text,text,integer,integer,boolean,numeric,integer) to authenticated;
-- RLS e autorização do próprio grupo; não soma pagamentos ou transferências.
create or replace function public.phase24_overview(p_group uuid)
returns jsonb language plpgsql stable security invoker set search_path='' as $$
declare today date:=(now() at time zone 'America/Sao_Paulo')::date;
 month_start date:=date_trunc('month',today::timestamp)::date;
 next_month date:=(month_start+interval '1 month')::date;
 history_start date:=(month_start-interval '5 months')::date;
 horizon_end date:=(month_start+interval '7 months')::date;
 result jsonb;
begin
 if auth.uid() is null or p_group is null or not coalesce(public.is_member_of(p_group),false) then raise exception 'Grupo não autorizado';end if;
 with totals as (
 select t.card_id,coalesce(sum(t.amount) filter(where t.status='pending'),0) as used,
 coalesce(sum(t.amount) filter(where t.status='pending' and t.due_date<today),0) as overdue,
 coalesce(sum(t.amount) filter(where t.status='pending' and t.due_date>=today and t.due_date<next_month),0) as current_due,
 coalesce(sum(t.amount) filter(where t.status='pending' and t.due_date>=next_month),0) as future,
 coalesce(sum(t.amount) filter(where t.status='pending' and t.due_date>=horizon_end),0) as after_horizon,
 coalesce(sum(t.amount) filter(where t.status='pending' and t.due_date is null),0) as undated,
 count(*) filter(where t.status='pending') as pending_count
 from public.transactions t where t.financial_group_id=p_group and t.type='expense' and t.card_id is not null group by t.card_id
 ), monthly as (
 select t.card_id,date_trunc('month',t.due_date::timestamp)::date as month,
 coalesce(sum(t.amount) filter(where t.status='paid'),0) as paid,
 coalesce(sum(t.amount) filter(where t.status='pending'),0) as pending
 from public.transactions t where t.financial_group_id=p_group and t.type='expense' and t.card_id is not null and t.due_date>=history_start and t.due_date<horizon_end and t.status in ('pending','paid')
 group by t.card_id,date_trunc('month',t.due_date::timestamp)::date
 ), cards as (
 select c.id,c.bank_name,c.card_name,c.active,c.credit_limit,c.alert_percent,c.closing_day,c.due_day,
 coalesce(t.used,0) as used,coalesce(t.overdue,0) as overdue,coalesce(t.current_due,0) as current_due,coalesce(t.future,0) as future,coalesce(t.after_horizon,0) as after_horizon,coalesce(t.undated,0) as undated,coalesce(t.pending_count,0) as pending_count,
 coalesce((select jsonb_agg(jsonb_build_object('month',to_char(m.month,'YYYY-MM'),'paid',m.paid,'pending',m.pending) order by m.month) from monthly m where m.card_id=c.id),'[]'::jsonb) as months
 from public.credit_cards c left join totals t on t.card_id=c.id where c.financial_group_id=p_group
 )
 select jsonb_build_object('today',today,'month',to_char(month_start,'YYYY-MM'),'cards',coalesce((select jsonb_agg(to_jsonb(c) order by c.bank_name,c.card_name,c.id) from cards c),'[]'::jsonb),
 'unassigned_pending',coalesce((select sum(amount) from public.transactions where financial_group_id=p_group and type='expense' and status='pending' and wallet_name='Cartão de Crédito' and card_id is null),0)) into result;
 return result;
end $$;
revoke all on function public.phase24_overview(uuid) from public,anon,authenticated;
grant execute on function public.phase24_overview(uuid) to authenticated;
create or replace function public.phase19_backup(p_group uuid)
returns jsonb language plpgsql stable security definer set search_path='' as $$
declare result jsonb;
begin
 if auth.uid() is null or p_group is null or not exists(select 1 from public.memberships where financial_group_id=p_group and user_id=auth.uid() and role='admin') then raise exception 'Somente administrador exporta o backup'; end if;
 select jsonb_build_object('format','erp-familiar','schema_version',24,'generated_at',now(),'financial_group_id',p_group,'tables',jsonb_build_object(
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
notify pgrst,'reload schema';
commit;
select column_name,data_type from information_schema.columns where table_schema='public' and table_name='credit_cards' and column_name in ('credit_limit','alert_percent') order by column_name;
