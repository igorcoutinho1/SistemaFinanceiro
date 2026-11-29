-- Fase 15: execute integralmente no SQL Editor antes de usar a nova versão.
-- Migração aditiva, sem alterações nos dados existentes.
begin;

create table if not exists public.card_settings (
 financial_group_id uuid primary key,
 closing_day integer not null check (closing_day between 1 and 31),
 due_day integer not null check (due_day between 1 and 31),
 updated_at timestamptz not null default now()
);
create table if not exists public.wallet_movements (
 id uuid primary key default gen_random_uuid(),
 financial_group_id uuid not null,
 kind text not null check (kind in ('transfer','invoice_payment','reversal')),
 source_wallet text not null,
 destination_wallet text not null,
 amount numeric(14,2) not null check (amount > 0 and amount <= 1000000000),
 movement_date date not null,
 invoice_due date,
 receipt_path text unique,
 reversal_of uuid unique references public.wallet_movements(id),
 created_by uuid not null,
 created_at timestamptz not null default now(),
 check (
  (kind in ('transfer','reversal') and source_wallet in ('Conta Principal','Reserva') and destination_wallet in ('Conta Principal','Reserva') and source_wallet <> destination_wallet and invoice_due is null and receipt_path is null and ((kind='reversal') = (reversal_of is not null)))
  or (kind='invoice_payment' and source_wallet='Conta Principal' and destination_wallet='Cartão de Crédito' and invoice_due is not null and movement_date=invoice_due and receipt_path is not null and reversal_of is null)
 )
);
create unique index if not exists phase15_invoice_once on public.wallet_movements(financial_group_id,invoice_due) where kind='invoice_payment';
create index if not exists phase15_movements_group_date on public.wallet_movements(financial_group_id,movement_date,id);
alter table public.transactions add column if not exists card_reference_date date;
alter table public.transactions add column if not exists card_installment_offset integer;
create index if not exists phase15_card_pending on public.transactions(financial_group_id,due_date) where card_reference_date is not null;

alter table public.card_settings enable row level security;
alter table public.wallet_movements enable row level security;
revoke all on public.card_settings, public.wallet_movements from public, anon, authenticated;
grant select on public.card_settings, public.wallet_movements to authenticated;
drop policy if exists phase15_read_settings on public.card_settings;
create policy phase15_read_settings on public.card_settings for select to authenticated
 using (auth.uid() is not null and public.is_member_of(financial_group_id));
drop policy if exists phase15_read_movements on public.wallet_movements;
create policy phase15_read_movements on public.wallet_movements for select to authenticated
 using (auth.uid() is not null and public.is_member_of(financial_group_id));

-- Função interna: valida vínculo real e bloqueia a linha durante a operação.
create or replace function public.phase15_role(p_group uuid)
returns text language plpgsql security invoker set search_path = '' as $$
declare v_role text;
begin
 if auth.uid() is null or p_group is null then raise exception 'Sessão inválida'; end if;
 select m.role::text into v_role from public.memberships m
 where m.financial_group_id=p_group and m.user_id=auth.uid() for share;
 if v_role is null or v_role not in ('admin','member') then raise exception 'Acesso ao grupo negado'; end if;
 return v_role;
end $$;
revoke all on function public.phase15_role(uuid) from public, anon, authenticated;

-- Primeiro fechamento >= data da compra. Vencimento estritamente após fechamento.
-- Dias 29/30/31 são ajustados ao último dia de cada mês.
create or replace function public.phase15_invoice_date(p_reference date,p_close integer,p_due integer,p_offset integer)
returns date language plpgsql immutable security invoker set search_path = '' as $$
declare v_month date; v_close date; v_due date;
begin
 if p_reference is null or p_reference not between date '2020-01-01' and date '2100-12-31'
 or p_close is null or p_close not between 1 and 31 or p_due is null or p_due not between 1 and 31
 or p_offset is null or p_offset not between 0 and 359 then raise exception 'Ciclo inválido'; end if;
 v_month := date_trunc('month',p_reference::timestamp)::date;
 v_close := v_month + (least(p_close,extract(day from (v_month+interval '1 month - 1 day'))::integer)-1);
 if p_reference>v_close then v_month := (v_month+interval '1 month')::date; end if;
 v_month := (v_month+make_interval(months=>p_offset))::date;
 v_close := v_month + (least(p_close,extract(day from (v_month+interval '1 month - 1 day'))::integer)-1);
 v_due := v_month + (least(p_due,extract(day from (v_month+interval '1 month - 1 day'))::integer)-1);
 if v_due<=v_close then
   v_month := (v_month+interval '1 month')::date;
   v_due := v_month + (least(p_due,extract(day from (v_month+interval '1 month - 1 day'))::integer)-1);
 end if;
 return v_due;
end $$;
revoke all on function public.phase15_invoice_date(date,integer,integer,integer) from public, anon, authenticated;
grant execute on function public.phase15_invoice_date(date,integer,integer,integer) to authenticated;

create or replace function public.phase15_save_card(p_group uuid,p_close integer,p_due integer)
returns void language plpgsql security definer set search_path = '' as $$
begin
 if public.phase15_role(p_group)<>'admin' then raise exception 'Somente administrador configura o cartão'; end if;
 perform pg_advisory_xact_lock(hashtextextended(p_group::text,15));
 insert into public.card_settings(financial_group_id,closing_day,due_day) values(p_group,p_close,p_due)
 on conflict(financial_group_id) do update set closing_day=excluded.closing_day,due_day=excluded.due_day,updated_at=now();
end $$;

-- Impede baixa individual ou alteração de uma compra vinculada à fatura.
-- SECURITY INVOKER é importante: o pagamento RPC roda com o papel proprietário,
-- enquanto chamadas diretas da API rodam como authenticated/anon.
create or replace function public.phase15_guard_card()
returns trigger language plpgsql security invoker set search_path = '' as $$
declare c public.card_settings%rowtype;
begin
 if tg_op='DELETE' then
   if old.card_reference_date is not null then
     perform pg_advisory_xact_lock(hashtextextended(old.financial_group_id::text,15));
     if old.status='paid' then raise exception 'Compra liquidada em fatura não pode ser excluída'; end if;
   end if;
   return old;
 end if;
 if tg_op='UPDATE' then
   if old.card_reference_date is not null or new.card_reference_date is not null then
     if old.card_reference_date is null or current_user in ('authenticated','anon') then
       raise exception 'Compra de cartão deve ser liquidada pela fatura';
     end if;
   end if;
   return new;
 end if;
 if new.card_reference_date is null then
   if new.card_installment_offset is not null then raise exception 'Referência do cartão ausente'; end if;
   return new;
 end if;
 if new.financial_group_id is null or new.type is distinct from 'expense' or new.wallet_name is distinct from 'Cartão de Crédito'
 or new.status is distinct from 'pending' or new.auto_debit is distinct from false or new.receipt_url is not null
 or new.amount is null or not (new.amount>0 and new.amount<=1000000000) or new.amount<>round(new.amount::numeric,2)
 or new.created_by is distinct from auth.uid() then raise exception 'Compra de cartão inválida'; end if;
 perform pg_advisory_xact_lock(hashtextextended(new.financial_group_id::text,15));
 select * into c from public.card_settings where financial_group_id=new.financial_group_id;
 if not found then raise exception 'Configure o cartão antes de lançar uma compra'; end if;
 new.due_date := public.phase15_invoice_date(new.card_reference_date,c.closing_day,c.due_day,new.card_installment_offset);
 if exists(select 1 from public.wallet_movements w where w.financial_group_id=new.financial_group_id and w.kind='invoice_payment' and w.invoice_due=new.due_date) then
   raise exception 'Essa fatura já foi paga. Não é possível adicionar compras ao ciclo liquidado';
 end if;
 return new;
end $$;
drop trigger if exists phase15_card_guard on public.transactions;
create trigger phase15_card_guard before insert or update or delete on public.transactions
 for each row execute function public.phase15_guard_card();
revoke all on function public.phase15_guard_card() from public, anon, authenticated;

create or replace function public.phase15_transfer(p_group uuid,p_id uuid,p_source text,p_destination text,p_amount numeric,p_date date)
returns uuid language plpgsql security definer set search_path = '' as $$
declare w public.wallet_movements%rowtype;
begin
 perform public.phase15_role(p_group);
 if p_id is null or p_source is null or p_destination is null or p_source not in ('Conta Principal','Reserva') or p_destination not in ('Conta Principal','Reserva') or p_source=p_destination
 or p_amount is null or not (p_amount>0 and p_amount<=1000000000) or p_amount<>round(p_amount,2)
 or p_date is null or p_date not between date '2020-01-01' and (now() at time zone 'America/Sao_Paulo')::date then raise exception 'Transferência inválida'; end if;
 perform pg_advisory_xact_lock(hashtextextended(p_group::text,15));
 select * into w from public.wallet_movements where id=p_id;
 if found then
   if w.financial_group_id=p_group and w.created_by=auth.uid() and w.kind='transfer' and w.source_wallet=p_source and w.destination_wallet=p_destination and w.amount=p_amount and w.movement_date=p_date then return w.id; end if;
   raise exception 'Identificador da operação já utilizado';
 end if;
 insert into public.wallet_movements(id,financial_group_id,kind,source_wallet,destination_wallet,amount,movement_date,created_by)
 values(p_id,p_group,'transfer',p_source,p_destination,p_amount,p_date,auth.uid());
 return p_id;
end $$;

create or replace function public.phase15_reverse_transfer(p_group uuid,p_id uuid)
returns uuid language plpgsql security definer set search_path = '' as $$
declare w public.wallet_movements%rowtype; v_id uuid;
begin
 if public.phase15_role(p_group)<>'admin' then raise exception 'Somente administrador pode estornar'; end if;
 perform pg_advisory_xact_lock(hashtextextended(p_group::text,15));
 select * into w from public.wallet_movements where id=p_id and financial_group_id=p_group and kind='transfer';
 if not found then raise exception 'Transferência não localizada'; end if;
 select id into v_id from public.wallet_movements where reversal_of=p_id;
 if found then return v_id; end if;
 insert into public.wallet_movements(financial_group_id,kind,source_wallet,destination_wallet,amount,movement_date,reversal_of,created_by)
 values(p_group,'reversal',w.destination_wallet,w.source_wallet,w.amount,w.movement_date,w.id,auth.uid()) returning id into v_id;
 return v_id;
end $$;

-- O pagamento confere todos os IDs e o total, exige comprovante do usuário e
-- grava a movimentação e a baixa numa única transação PostgreSQL.
create or replace function public.phase15_pay_invoice(p_group uuid,p_due date,p_expected_ids text[],p_amount numeric,p_receipt_path text)
returns uuid language plpgsql security definer set search_path = '' as $$
declare v_ids text[]; v_total numeric; v_id uuid; v_receipt text; v_count integer;
begin
 perform public.phase15_role(p_group);
 if p_due is null or p_expected_ids is null or cardinality(p_expected_ids)=0 or p_amount is null
 or not (p_amount>0 and p_amount<=1000000000)
 or p_receipt_path is null or p_receipt_path !~ '^phase15-[0-9a-f-]{36}\.(pdf|jpg|jpeg|png|webp)$' then raise exception 'Dados do pagamento inválidos'; end if;
 perform pg_advisory_xact_lock(hashtextextended(p_group::text,15));
 if exists(select 1 from public.wallet_movements where financial_group_id=p_group and kind='invoice_payment' and invoice_due=p_due) then raise exception 'Fatura já liquidada'; end if;
 -- Não aceitar recibo de outro usuário nem caminho arbitrário.
 if not exists(select 1 from storage.objects where bucket_id='receipts' and name=p_receipt_path and owner_id=auth.uid()::text) then raise exception 'Comprovante não encontrado ou sem autorização'; end if;
 perform 1 from public.transactions where financial_group_id=p_group and card_reference_date is not null and due_date=p_due and status='pending' for update;
 select array_agg(id::text),sum(amount) into v_ids,v_total from public.transactions
 where financial_group_id=p_group and card_reference_date is not null and due_date=p_due and status='pending';
 if v_ids is null or cardinality(v_ids)<>cardinality(p_expected_ids) or not (v_ids @> p_expected_ids and p_expected_ids @> v_ids) or v_total is distinct from p_amount then
   raise exception 'Fatura mudou. Atualize e confira os lançamentos antes de pagar';
 end if;
 v_receipt := 'https://bwohtlstxxbbinfqbjjm.supabase.co/storage/v1/object/public/receipts/'||p_receipt_path;
 insert into public.wallet_movements(financial_group_id,kind,source_wallet,destination_wallet,amount,movement_date,invoice_due,receipt_path,created_by)
 values(p_group,'invoice_payment','Conta Principal','Cartão de Crédito',v_total,p_due,p_due,p_receipt_path,auth.uid()) returning id into v_id;
 update public.transactions set status='paid',receipt_url=v_receipt where financial_group_id=p_group and card_reference_date is not null and due_date=p_due and status='pending';
 get diagnostics v_count=row_count;
 if v_count<>cardinality(v_ids) then raise exception 'Fatura mudou durante a baixa'; end if;
 return v_id;
end $$;

revoke all on function public.phase15_save_card(uuid,integer,integer), public.phase15_transfer(uuid,uuid,text,text,numeric,date), public.phase15_reverse_transfer(uuid,uuid), public.phase15_pay_invoice(uuid,date,text[],numeric,text) from public, anon, authenticated;
grant execute on function public.phase15_save_card(uuid,integer,integer), public.phase15_transfer(uuid,uuid,text,text,numeric,date), public.phase15_reverse_transfer(uuid,uuid), public.phase15_pay_invoice(uuid,date,text[],numeric,text) to authenticated;

do $$
declare t text;
begin
 foreach t in array array['card_settings','wallet_movements'] loop
  if not exists(select 1 from pg_publication_tables where pubname='supabase_realtime' and schemaname='public' and tablename=t) then
   execute format('alter publication supabase_realtime add table public.%I',t);
  end if;
 end loop;
end $$;
notify pgrst, 'reload schema';
commit;

-- Verificação de instalação (somente leitura).
select public.phase15_invoice_date(date '2026-12-08',7,15,0) as depois_do_fechamento,
       public.phase15_invoice_date(date '2026-12-07',7,15,1) as segunda_parcela;
