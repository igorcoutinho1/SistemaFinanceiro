-- Fase 20: Telegram, email e central interna. Execute após 019.
begin;
create table if not exists public.notification_preferences(
 user_id uuid primary key references auth.users(id) on delete cascade,
 whatsapp text check(whatsapp is null or whatsapp ~ '^\+[1-9][0-9]{7,14}$'),
 payment boolean not null default true, income boolean not null default false,
 due5 boolean not null default true,due3 boolean not null default false,due0 boolean not null default true,overdue boolean not null default true,
 invoices boolean not null default true,reminder_hour integer not null default 8 check(reminder_hour between 0 and 23),
 email_enabled boolean not null default false,telegram_enabled boolean not null default false,
 telegram_chat text unique,link_code text unique,link_expires timestamptz,
 updated_at timestamptz not null default now()
);
create table if not exists public.notification_config(
 id integer primary key check(id=1),telegram_bot text check(telegram_bot is null or telegram_bot ~ '^[A-Za-z0-9_]{5,32}$')
);
insert into public.notification_config(id) values(1) on conflict do nothing;
create table if not exists public.family_notifications(
 id uuid primary key default gen_random_uuid(),
 financial_group_id uuid not null,recipient_id uuid not null references auth.users(id) on delete cascade,
 event_key text not null,kind text not null,title text not null,body text not null,
 reference_id text,card_id uuid,due_date date,
 created_at timestamptz not null default now(),read_at timestamptz,
 dispatched_at timestamptz,delivery_result text,
 unique(recipient_id,financial_group_id,event_key)
);
create index if not exists phase20_inbox on public.family_notifications(recipient_id,financial_group_id,created_at desc,id);
create index if not exists phase20_queue on public.family_notifications(created_at,id) where dispatched_at is null;
alter table public.notification_preferences enable row level security;
alter table public.notification_config enable row level security;
alter table public.family_notifications enable row level security;
revoke all on public.notification_preferences,public.notification_config,public.family_notifications from public,anon,authenticated;
grant select on public.family_notifications to authenticated;
grant update,select on public.family_notifications to service_role;
drop policy if exists phase20_inbox_read on public.family_notifications;
create policy phase20_inbox_read on public.family_notifications for select to authenticated
 using(recipient_id=auth.uid() and public.is_member_of(financial_group_id));

create or replace function public.phase20_settings()
returns jsonb language plpgsql security definer set search_path='' as $$
declare p public.notification_preferences%rowtype; addr text; confirmed boolean; bot text;
begin
 if auth.uid() is null then raise exception 'Sessão inválida';end if;
 insert into public.notification_preferences(user_id) values(auth.uid()) on conflict do nothing;
 select * into p from public.notification_preferences where user_id=auth.uid();
 select email,email_confirmed_at is not null into addr,confirmed from auth.users where id=auth.uid();
 select telegram_bot into bot from public.notification_config where id=1;
 return (to_jsonb(p)-'link_code'-'link_expires'-'telegram_chat')||jsonb_build_object('telegram_linked',p.telegram_chat is not null,'telegram_bot',bot,'email',addr,'email_confirmed',coalesce(confirmed,false));
end $$;
create or replace function public.phase20_save(p jsonb)
returns jsonb language plpgsql security definer set search_path='' as $$
declare phone text;
begin
 if auth.uid() is null or p is null or jsonb_typeof(p)<>'object' then raise exception 'Dados inválidos';end if;
 phone:=nullif(btrim(p->>'whatsapp'),'');
 if phone is not null and phone !~ '^\+[1-9][0-9]{7,14}$' then raise exception 'Informe o WhatsApp com DDI, ex.: +5514999999999';end if;
 if (p->>'email_enabled')::boolean and not exists(select 1 from auth.users where id=auth.uid() and email is not null and email_confirmed_at is not null) then raise exception 'Confirme seu e-mail primeiro';end if;
 insert into public.notification_preferences(user_id) values(auth.uid()) on conflict do nothing;
 update public.notification_preferences set whatsapp=phone,
 payment=(p->>'payment')::boolean,income=(p->>'income')::boolean,due5=(p->>'due5')::boolean,due3=(p->>'due3')::boolean,
 due0=(p->>'due0')::boolean,overdue=(p->>'overdue')::boolean,invoices=(p->>'invoices')::boolean,
 reminder_hour=(p->>'reminder_hour')::integer,email_enabled=(p->>'email_enabled')::boolean,
 telegram_enabled=(p->>'telegram_enabled')::boolean and telegram_chat is not null,updated_at=now() where user_id=auth.uid();
 return public.phase20_settings();
end $$;
create or replace function public.phase20_telegram_link(p_unlink boolean)
returns text language plpgsql security definer set search_path='' as $$
declare c text;b text;
begin
 if auth.uid() is null then raise exception 'Sessão inválida';end if;
 perform public.phase20_settings();
 if p_unlink then update public.notification_preferences set telegram_chat=null,telegram_enabled=false,link_code=null,link_expires=null where user_id=auth.uid();return null;end if;
 select telegram_bot into b from public.notification_config where id=1;
 if b is null then raise exception 'Bot ainda não configurado';end if;
 c:=replace(gen_random_uuid()::text,'-','');
 update public.notification_preferences set link_code=c,link_expires=now()+interval '10 minutes' where user_id=auth.uid();
 return 'https://t.me/'||b||'?start='||c;
end $$;
create or replace function public.phase20_bind_telegram(p_code text,p_chat text)
returns boolean language plpgsql security definer set search_path='' as $$
declare n integer;
begin
 if p_code is null or p_code !~ '^[0-9a-f]{32}$' or p_chat is null or p_chat !~ '^[1-9][0-9]{0,19}$' then return false;end if;
 perform pg_advisory_xact_lock(hashtextextended(p_chat,20));
 if exists(select 1 from public.notification_preferences where telegram_chat=p_chat and link_code is distinct from p_code) then return false;end if;
 update public.notification_preferences set telegram_chat=p_chat,telegram_enabled=true,link_code=null,link_expires=null where link_code=p_code and link_expires>now();
 get diagnostics n=row_count;return n=1;
end $$;

create or replace function public.phase20_emit(g uuid,k text,kind text,ttl text,msg text,ref text,card uuid,due date)
returns void language plpgsql security definer set search_path='' as $$
begin
 insert into public.family_notifications(financial_group_id,recipient_id,event_key,kind,title,body,reference_id,card_id,due_date)
 select g,m.user_id,k,kind,ttl,msg,ref,card,due from public.memberships m
 left join public.notification_preferences p on p.user_id=m.user_id
 where m.financial_group_id=g and case kind when 'paid' then coalesce(p.payment,true) when 'income' then coalesce(p.income,false)
 when 'invoice_paid' then coalesce(p.payment,true) and coalesce(p.invoices,true) else false end
 on conflict(recipient_id,financial_group_id,event_key) do nothing;
end $$;
create or replace function public.phase20_transaction_event()
returns trigger language plpgsql security definer set search_path='' as $$
declare changed boolean;k text;
begin
 if tg_op='INSERT' then changed:=new.status='paid';else changed:=new.status='paid' and old.status is distinct from 'paid';end if;
 if changed and new.card_reference_date is null and new.type in ('income','expense') then
 k:=case when new.type='income' then 'income' else 'paid' end;
 perform public.phase20_emit(new.financial_group_id,'paid:'||new.id::text||':'||new.edit_revision::text,k,
 case when k='income' then 'Receita recebida' else 'Despesa paga' end,
 coalesce(new.title,'Lançamento')||' · R$ '||replace(to_char(new.amount,'FM999999999999990.00'),'.',','),new.id::text,null,new.due_date);
 end if;return new;
end $$;
drop trigger if exists phase20_transaction_event on public.transactions;
create trigger phase20_transaction_event after insert or update on public.transactions for each row execute function public.phase20_transaction_event();
create or replace function public.phase20_invoice_event()
returns trigger language plpgsql security definer set search_path='' as $$
declare label text;
begin
 if new.kind='invoice_payment' then
 select bank_name||' · '||card_name into label from public.credit_cards where financial_group_id=new.financial_group_id and id=new.card_id;
 perform public.phase20_emit(new.financial_group_id,'invoice_paid:'||new.id::text,'invoice_paid','Fatura paga',
 coalesce(label,'Cartão')||' · R$ '||replace(to_char(new.amount,'FM999999999999990.00'),'.',','),new.id::text,new.card_id,new.invoice_due);
 end if;return new;
end $$;
drop trigger if exists phase20_invoice_event on public.wallet_movements;
create trigger phase20_invoice_event after insert on public.wallet_movements for each row execute function public.phase20_invoice_event();

-- São Paulo. Faturas agrupadas por cartão e vencimento.
create or replace function public.phase20_reminders()
returns integer language plpgsql security definer set search_path='' as $$
declare d date;h integer;n integer;
begin
 d:=(now() at time zone 'America/Sao_Paulo')::date;h:=extract(hour from now() at time zone 'America/Sao_Paulo')::integer;
 with obligations as (
 select t.financial_group_id,t.id::text as ref,null::uuid as card,t.due_date,coalesce(t.title,'Despesa') as label,t.amount
 from public.transactions t where t.type='expense' and t.status='pending' and t.card_id is null and t.due_date in (d+5,d+3,d,d-1)
 union all
 select t.financial_group_id,null::text,t.card_id,t.due_date,c.bank_name||' · '||c.card_name,sum(t.amount)
 from public.transactions t join public.credit_cards c on c.id=t.card_id and c.financial_group_id=t.financial_group_id
 where t.type='expense' and t.status='pending' and t.due_date in (d+5,d+3,d,d-1)
 group by t.financial_group_id,t.card_id,t.due_date,c.bank_name,c.card_name
 )
 insert into public.family_notifications(financial_group_id,recipient_id,event_key,kind,title,body,reference_id,card_id,due_date)
 select o.financial_group_id,m.user_id,'due:'||coalesce(o.ref,'card:'||o.card::text)||':'||o.due_date::text||':'||(o.due_date-d)::text,
 case when o.card is null then 'due' else 'invoice_due' end,
 (case when o.card is null then 'Conta' else 'Fatura' end)||case o.due_date-d when 5 then ' vence em 5 dias' when 3 then ' vence em 3 dias' when 0 then ' vence hoje' else ' vencida' end,
 o.label||' · R$ '||replace(to_char(o.amount,'FM999999999999990.00'),'.',',')||' · '||to_char(o.due_date,'DD/MM/YYYY'),o.ref,o.card,o.due_date
 from obligations o join public.memberships m using(financial_group_id)
 left join public.notification_preferences p on p.user_id=m.user_id
 where h>=coalesce(p.reminder_hour,8) and (o.card is null or coalesce(p.invoices,true))
 and case o.due_date-d when 5 then coalesce(p.due5,true) when 3 then coalesce(p.due3,false) when 0 then coalesce(p.due0,true) when -1 then coalesce(p.overdue,true) else false end
 on conflict(recipient_id,financial_group_id,event_key) do nothing;
 get diagnostics n=row_count;return n;
end $$;
create or replace function public.phase20_read(p_group uuid,p_id uuid)
returns void language plpgsql security definer set search_path='' as $$
begin
 if auth.uid() is null or not coalesce(public.is_member_of(p_group),false) then raise exception 'Grupo inválido';end if;
 update public.family_notifications set read_at=now() where recipient_id=auth.uid() and financial_group_id=p_group and read_at is null and (p_id is null or id=p_id);
end $$;
create or replace function public.phase20_test(p_group uuid)
returns void language plpgsql security definer set search_path='' as $$
begin
 if auth.uid() is null or not coalesce(public.is_member_of(p_group),false) then raise exception 'Grupo inválido';end if;
 perform pg_advisory_xact_lock(hashtextextended(auth.uid()::text,20));
 if exists(select 1 from public.family_notifications where recipient_id=auth.uid() and kind='test' and created_at>now()-interval '5 minutes') then raise exception 'Aguarde cinco minutos antes de testar novamente';end if;
 insert into public.family_notifications(financial_group_id,recipient_id,event_key,kind,title,body)
 values(p_group,auth.uid(),'test:'||gen_random_uuid()::text,'test','Notificação de teste','A central de notificações está funcionando.');
end $$;

-- Reserva atômica de lote. Sem reenvio automático após tentativa ambígua.
create or replace function public.phase20_claim()
returns setof uuid language plpgsql security definer set search_path='' as $$
begin
 update public.family_notifications set dispatched_at=now(),delivery_result='expirado' where dispatched_at is null and created_at<now()-interval '1 day';
 return query with picked as (
 select n.id from public.family_notifications n where n.dispatched_at is null order by n.created_at,n.id limit 20 for update skip locked
 ) update public.family_notifications n set dispatched_at=now(),delivery_result='em processamento' from picked where n.id=picked.id returning n.id;
end $$;
create or replace function public.phase20_targets(p_id uuid)
returns jsonb language plpgsql security definer set search_path='' as $$
declare n public.family_notifications%rowtype;p public.notification_preferences%rowtype;addr text;
begin
 select * into n from public.family_notifications where id=p_id and delivery_result='em processamento';
 if not found or not exists(select 1 from public.memberships where user_id=n.recipient_id and financial_group_id=n.financial_group_id) then return null;end if;
 select * into p from public.notification_preferences where user_id=n.recipient_id;
 if n.kind in ('due','invoice_due') then
  if not exists(select 1 from public.transactions t where t.financial_group_id=n.financial_group_id and t.type='expense' and t.status='pending' and t.due_date=n.due_date and
   ((n.card_id is not null and t.card_id=n.card_id) or (n.card_id is null and t.id::text=n.reference_id))) then return null;end if;
  if n.card_id is not null and not coalesce(p.invoices,true) then return null;end if;
  if (n.due_date-(now() at time zone 'America/Sao_Paulo')::date)::text is distinct from split_part(n.event_key,':',array_length(string_to_array(n.event_key,':'),1)) then return null;end if;
  if not (case n.due_date-(now() at time zone 'America/Sao_Paulo')::date when 5 then coalesce(p.due5,true) when 3 then coalesce(p.due3,false) when 0 then coalesce(p.due0,true) when -1 then coalesce(p.overdue,true) else false end) then return null;end if;
 elsif (n.kind='paid' and not coalesce(p.payment,true)) or (n.kind='income' and not coalesce(p.income,false)) or (n.kind='invoice_paid' and not(coalesce(p.payment,true) and coalesce(p.invoices,true))) then return null;
 end if;
 if p.email_enabled then select email into addr from auth.users where id=n.recipient_id and email_confirmed_at is not null;end if;
 return jsonb_build_object('title',n.title,'email',addr,'telegram',case when p.telegram_enabled then p.telegram_chat else null end);
end $$;
revoke all on function public.phase20_emit(uuid,text,text,text,text,text,uuid,date),public.phase20_transaction_event(),public.phase20_invoice_event(),public.phase20_reminders(),public.phase20_claim(),public.phase20_targets(uuid),public.phase20_bind_telegram(text,text) from public,anon,authenticated;
grant execute on function public.phase20_claim(),public.phase20_targets(uuid),public.phase20_bind_telegram(text,text) to service_role;
revoke all on function public.phase20_settings(),public.phase20_save(jsonb),public.phase20_telegram_link(boolean),public.phase20_read(uuid,uuid),public.phase20_test(uuid) from public,anon,authenticated;
grant execute on function public.phase20_settings(),public.phase20_save(jsonb),public.phase20_telegram_link(boolean),public.phase20_read(uuid,uuid),public.phase20_test(uuid) to authenticated;
do $$begin
 if not exists(select 1 from pg_publication_tables where pubname='supabase_realtime' and schemaname='public' and tablename='family_notifications') then alter publication supabase_realtime add table public.family_notifications;end if;
end $$;
notify pgrst,'reload schema';
commit;
select tablename,rowsecurity from pg_tables where schemaname='public' and tablename in ('notification_preferences','notification_config','family_notifications') order by tablename;
