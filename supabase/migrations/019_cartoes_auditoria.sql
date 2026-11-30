-- Fase 19: executar após 015–018. Backup antes da migração.
-- A migração preserva valores, datas, comprovantes e configurações existentes.
begin;
create table if not exists public.credit_cards(
 id uuid primary key,
 financial_group_id uuid not null,
 bank_name text not null check(char_length(btrim(bank_name)) between 1 and 80),
 card_name text not null check(char_length(btrim(card_name)) between 1 and 80),
 closing_day integer check(closing_day between 1 and 31),
 due_day integer check(due_day between 1 and 31),
 active boolean not null default true,
 legacy boolean not null default false,
 revision bigint not null default 0,
 created_by uuid,
 created_at timestamptz not null default now(),
 updated_at timestamptz not null default now(),
 unique(financial_group_id,id),
 check((closing_day is null)=(due_day is null))
);
create unique index if not exists phase19_legacy_card on public.credit_cards(financial_group_id) where legacy;
alter table public.credit_cards enable row level security;
revoke all on public.credit_cards from public,anon,authenticated;
grant select on public.credit_cards to authenticated;
drop policy if exists phase19_cards_read on public.credit_cards;
create policy phase19_cards_read on public.credit_cards for select to authenticated using(auth.uid() is not null and public.is_member_of(financial_group_id));
alter table public.transactions add column if not exists card_id uuid;
alter table public.wallet_movements add column if not exists card_id uuid;

-- Cria o cartão original apenas para grupos que já tinham configurações ou faturas.
-- Sem configuração antiga, não inventa dias: administrador precisa preencher.
insert into public.credit_cards(id,financial_group_id,bank_name,card_name,closing_day,due_day,legacy,active)
select gen_random_uuid(),g.financial_group_id,'Banco não informado','Cartão original',c.closing_day,c.due_day,true,c.financial_group_id is not null
from (
 select financial_group_id from public.card_settings
 union select financial_group_id from public.transactions where card_reference_date is not null
 union select financial_group_id from public.wallet_movements where kind='invoice_payment'
) g left join public.card_settings c using(financial_group_id)
where not exists(select 1 from public.credit_cards k where k.financial_group_id=g.financial_group_id and k.legacy)
on conflict do nothing;
update public.transactions t set card_id=c.id from public.credit_cards c
where c.legacy and c.financial_group_id=t.financial_group_id and t.card_reference_date is not null and t.card_id is null;
update public.wallet_movements w set card_id=c.id from public.credit_cards c
where c.legacy and c.financial_group_id=w.financial_group_id and w.kind='invoice_payment' and w.card_id is null;
do $$
begin
 if not exists(select 1 from pg_constraint where conrelid='public.transactions'::regclass and conname='phase19_transaction_card_fk') then
  alter table public.transactions add constraint phase19_transaction_card_fk foreign key(financial_group_id,card_id) references public.credit_cards(financial_group_id,id);
  alter table public.transactions add constraint phase19_transaction_card_check check((card_reference_date is null)=(card_id is null));
 end if;
 if not exists(select 1 from pg_constraint where conrelid='public.wallet_movements'::regclass and conname='phase19_movement_card_fk') then
  alter table public.wallet_movements add constraint phase19_movement_card_fk foreign key(financial_group_id,card_id) references public.credit_cards(financial_group_id,id);
  alter table public.wallet_movements add constraint phase19_movement_card_check check((kind='invoice_payment')=(card_id is not null));
 end if;
end $$;
drop index if exists public.phase15_invoice_once;
create unique index if not exists phase19_invoice_once on public.wallet_movements(financial_group_id,card_id,invoice_due) where kind='invoice_payment';
create index if not exists phase19_card_invoice on public.transactions(financial_group_id,card_id,due_date) where card_id is not null;

create or replace function public.phase19_save_card(p_group uuid,p_id uuid,p_revision bigint,p_bank text,p_name text,p_close integer,p_due integer,p_active boolean)
returns uuid language plpgsql security definer set search_path='' as $$
declare c public.credit_cards%rowtype;
begin
 if public.phase15_role(p_group)<>'admin' then raise exception 'Somente administrador gerencia cartões'; end if;
 if p_id is null or p_bank is null or char_length(btrim(p_bank)) not between 1 and 80 or p_name is null or char_length(btrim(p_name)) not between 1 and 80
 or p_close is null or p_close not between 1 and 31 or p_due is null or p_due not between 1 and 31 or p_active is null then raise exception 'Dados do cartão inválidos'; end if;
 perform pg_advisory_xact_lock(hashtextextended(p_group::text,15));
 select * into c from public.credit_cards where financial_group_id=p_group and id=p_id for update;
 if not found then
  if p_revision is not null then raise exception 'Cartão não encontrado'; end if;
  insert into public.credit_cards(id,financial_group_id,bank_name,card_name,closing_day,due_day,active,created_by) values(p_id,p_group,btrim(p_bank),btrim(p_name),p_close,p_due,p_active,auth.uid());
 elsif p_revision is null then
  if c.created_by=auth.uid() and c.bank_name=btrim(p_bank) and c.card_name=btrim(p_name) and c.closing_day=p_close and c.due_day=p_due and c.active=p_active then return c.id; end if;
  raise exception 'Identificador já utilizado';
 else
  if c.revision is distinct from p_revision then raise exception 'Cartão alterado. Atualize o cadastro'; end if;
  update public.credit_cards set bank_name=btrim(p_bank),card_name=btrim(p_name),closing_day=p_close,due_day=p_due,active=p_active,revision=revision+1,updated_at=now() where id=p_id;
 end if;
 return p_id;
end $$;
create or replace function public.phase15_guard_card()
returns trigger language plpgsql security invoker set search_path = '' as $$
declare c public.credit_cards%rowtype;
begin
 if tg_op='DELETE' then
   if old.card_reference_date is not null then
     perform pg_advisory_xact_lock(hashtextextended(old.financial_group_id::text,15));
     if old.status='paid' then raise exception 'Compra liquidada em fatura não pode ser excluída'; end if;
   end if;
   return old;
 end if;
 if tg_op='UPDATE' then
   if new.card_id is distinct from old.card_id then raise exception 'Cartão do lançamento é imutável'; end if;
   if old.card_reference_date is not null or new.card_reference_date is not null then
     if old.card_reference_date is null or current_user in ('authenticated','anon') then
       raise exception 'Compra de cartão deve ser liquidada pela fatura';
     end if;
   end if;
   return new;
 end if;
 if new.card_reference_date is null then
   if new.card_installment_offset is not null or new.card_id is not null or (new.type='expense' and new.wallet_name='Cartão de Crédito') then raise exception 'Selecione um cartão cadastrado para esta compra'; end if;
   return new;
 end if;
 if new.financial_group_id is null or new.type is distinct from 'expense' or new.wallet_name is distinct from 'Cartão de Crédito'
 or new.status is distinct from 'pending' or new.auto_debit is distinct from false or new.receipt_url is not null
 or new.amount is null or not (new.amount>0 and new.amount<=1000000000) or new.amount<>round(new.amount::numeric,2)
 or new.created_by is distinct from auth.uid() then raise exception 'Compra de cartão inválida'; end if;
 perform pg_advisory_xact_lock(hashtextextended(new.financial_group_id::text,15));
 select * into c from public.credit_cards where financial_group_id=new.financial_group_id and id=new.card_id and active;
 if not found or c.closing_day is null or c.due_day is null then raise exception 'Selecione um cartão ativo e configurado'; end if;
 new.due_date := public.phase15_invoice_date(new.card_reference_date,c.closing_day,c.due_day,new.card_installment_offset);
 if exists(select 1 from public.wallet_movements w where w.financial_group_id=new.financial_group_id and w.kind='invoice_payment' and w.card_id=new.card_id and w.invoice_due=new.due_date) then
   raise exception 'Essa fatura já foi paga. Não é possível adicionar compras ao ciclo liquidado';
 end if;
 return new;
end $$;
create or replace function public.phase19_pay_invoice(p_group uuid,p_card uuid,p_due date,p_expected_ids text[],p_amount numeric,p_receipt_path text)
returns uuid language plpgsql security definer set search_path = '' as $$
declare v_ids text[]; v_total numeric; v_id uuid; v_receipt text; v_count integer;
begin
 perform public.phase15_role(p_group);
 if p_card is null or p_due is null or p_expected_ids is null or cardinality(p_expected_ids)=0 or p_amount is null
 or not (p_amount>0 and p_amount<=1000000000)
 or p_receipt_path is null or p_receipt_path !~ '^phase15-[0-9a-f-]{36}\.(pdf|jpg|jpeg|png|webp)$' then raise exception 'Dados do pagamento inválidos'; end if;
 perform pg_advisory_xact_lock(hashtextextended(p_group::text,15));
 if not exists(select 1 from public.credit_cards where financial_group_id=p_group and id=p_card) then raise exception 'Cartão não encontrado'; end if;
 if exists(select 1 from public.wallet_movements where financial_group_id=p_group and kind='invoice_payment' and card_id=p_card and invoice_due=p_due) then raise exception 'Fatura já liquidada'; end if;
 -- Não aceitar recibo de outro usuário nem caminho arbitrário.
 if not exists(select 1 from storage.objects where bucket_id='receipts' and name=p_receipt_path and owner_id=auth.uid()::text) then raise exception 'Comprovante não encontrado ou sem autorização'; end if;
 perform 1 from public.transactions where financial_group_id=p_group and card_id=p_card and card_reference_date is not null and due_date=p_due and status='pending' for update;
 select array_agg(id::text),sum(amount) into v_ids,v_total from public.transactions
 where financial_group_id=p_group and card_id=p_card and card_reference_date is not null and due_date=p_due and status='pending';
 if v_ids is null or cardinality(v_ids)<>cardinality(p_expected_ids) or not (v_ids @> p_expected_ids and p_expected_ids @> v_ids) or v_total is distinct from p_amount then
   raise exception 'Fatura mudou. Atualize e confira os lançamentos antes de pagar';
 end if;
 v_receipt := 'https://bwohtlstxxbbinfqbjjm.supabase.co/storage/v1/object/public/receipts/'||p_receipt_path;
 insert into public.wallet_movements(financial_group_id,kind,source_wallet,destination_wallet,amount,movement_date,invoice_due,receipt_path,created_by,card_id)
 values(p_group,'invoice_payment','Conta Principal','Cartão de Crédito',v_total,p_due,p_due,p_receipt_path,auth.uid(),p_card) returning id into v_id;
 update public.transactions set status='paid',receipt_url=v_receipt where financial_group_id=p_group and card_id=p_card and card_reference_date is not null and due_date=p_due and status='pending';
 get diagnostics v_count=row_count;
 if v_count<>cardinality(v_ids) then raise exception 'Fatura mudou durante a baixa'; end if;
 return v_id;
end $$;
create or replace function public.phase16_receipt(p_group uuid,p_id text,p_revision bigint,p_path text)
returns bigint language plpgsql security definer set search_path='' as $$
declare t public.transactions%rowtype; r text; v_url text; v_revision bigint; w public.wallet_movements%rowtype;
begin
 r:=public.phase15_role(p_group);
 if p_id is null or p_revision is null or p_path is null or p_path !~ '^phase16-[0-9a-f-]{36}\.(pdf|jpg|png|webp)$' then raise exception 'Comprovante inválido'; end if;
 perform pg_advisory_xact_lock(hashtextextended(p_group::text,15));
 select * into t from public.transactions where financial_group_id=p_group and id::text=p_id for update;
 if not found then raise exception 'Lançamento não encontrado'; end if;
 if t.edit_revision is distinct from p_revision then raise exception 'Lançamento alterado. Abra novamente'; end if;
 if t.status is distinct from 'paid' then raise exception 'Disponível somente para lançamentos liquidados'; end if;
 if r<>'admin' and (t.created_by is distinct from auth.uid() or t.card_reference_date is not null) then raise exception 'Sem permissão para este comprovante'; end if;
 if not exists(select 1 from storage.objects where bucket_id='receipts' and name=p_path and owner_id=auth.uid()::text) then raise exception 'Arquivo não encontrado ou sem autorização'; end if;
 v_url:='https://bwohtlstxxbbinfqbjjm.supabase.co/storage/v1/object/public/receipts/'||p_path;
 if exists(select 1 from public.transactions where receipt_url=v_url) then raise exception 'Comprovante já utilizado'; end if;
 if t.card_reference_date is not null then
  select * into w from public.wallet_movements where financial_group_id=p_group and kind='invoice_payment' and card_id=t.card_id and invoice_due=t.due_date for update;
  if not found then raise exception 'Pagamento da fatura não encontrado'; end if;
  update public.wallet_movements set receipt_path=p_path where id=w.id;
  update public.transactions set receipt_url=v_url where financial_group_id=p_group and card_id=t.card_id and card_reference_date is not null and due_date=t.due_date and status='paid';
  select edit_revision into v_revision from public.transactions where id=t.id;
 else
  update public.transactions set receipt_url=v_url where financial_group_id=p_group and id=t.id returning edit_revision into v_revision;
 end if;
 return v_revision;
end $$;
create or replace function public.phase16_search(p_group uuid,p_term text,p_amount numeric,p_status text,p_type text,p_offset integer)
returns setof public.transactions language plpgsql stable security invoker set search_path='' as $$
begin
 if auth.uid() is null or p_group is null or not coalesce(public.is_member_of(p_group),false) then raise exception 'Grupo não autorizado'; end if;
 if p_term is null or char_length(p_term)>200 or p_status is null or p_status not in ('all','pending','paid')
 or p_type is null or p_type not in ('all','income','expense') or p_offset is null or p_offset<0
 or (p_amount is not null and not (p_amount>0 and p_amount<=1000000000)) then raise exception 'Pesquisa inválida'; end if;
 return query select t.* from public.transactions t where t.financial_group_id=p_group
 and (p_status='all' or t.status=p_status) and (p_type='all' or t.type=p_type)
 and ((p_term='' and p_amount is null)
 or (p_term<>'' and (strpos(lower(coalesce(t.title,'')),lower(p_term))>0
 or strpos(lower(coalesce(t.category_name,'')),lower(p_term))>0
 or strpos(lower(coalesce(t.created_by_name,'')),lower(p_term))>0
 or strpos(lower(coalesce(t.wallet_name,'')),lower(p_term))>0
 or exists(select 1 from public.credit_cards c where c.financial_group_id=t.financial_group_id and c.id=t.card_id and (strpos(lower(c.bank_name),lower(p_term))>0 or strpos(lower(c.card_name),lower(p_term))>0))))
 or (p_amount is not null and t.amount=p_amount))
 order by t.due_date desc nulls last,t.id desc limit 51 offset p_offset;
end $$;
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
   and t.card_id is not distinct from a.card_id
   order by t.due_date,t.id limit 500;
 else raise exception 'Escopo de exclusão inválido';
 end if;
end $$;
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
     and (t.created_by is distinct from new.created_by or t.type is distinct from new.type or t.card_id is distinct from new.card_id or split_part(t.installment_info,'/',2)<>split_part(new.installment_info,'/',2))) then
   raise exception 'Série de parcelamento incompatível';
  end if;
 end if;
 return new;
end $$;

-- Desativa RPCs antigas que não possuem identificação individual do cartão.
revoke all on function public.phase15_save_card(uuid,integer,integer),public.phase15_pay_invoice(uuid,date,text[],numeric,text) from public,anon,authenticated;
revoke all on function public.phase19_save_card(uuid,uuid,bigint,text,text,integer,integer,boolean),public.phase19_pay_invoice(uuid,uuid,date,text[],numeric,text) from public,anon,authenticated;
grant execute on function public.phase19_save_card(uuid,uuid,bigint,text,text,integer,integer,boolean),public.phase19_pay_invoice(uuid,uuid,date,text[],numeric,text) to authenticated;

-- Auditoria a partir desta instalação. Não inventa eventos históricos.
create table if not exists public.audit_log(
 id bigint generated always as identity primary key,
 financial_group_id uuid not null,
 actor_id uuid,
 actor_label text,
 table_name text not null,
 operation text not null check(operation in ('INSERT','UPDATE','DELETE')),
 record_id text,
 old_data jsonb,
 new_data jsonb,
 created_at timestamptz not null default now()
);
create index if not exists phase19_audit_group_time on public.audit_log(financial_group_id,created_at desc,id desc);
alter table public.audit_log enable row level security;
revoke all on public.audit_log from public,anon,authenticated;
grant select on public.audit_log to authenticated;
drop policy if exists phase19_audit_read on public.audit_log;
create policy phase19_audit_read on public.audit_log for select to authenticated using (
 auth.uid() is not null and exists(select 1 from public.memberships m where m.financial_group_id=audit_log.financial_group_id and m.user_id=auth.uid() and m.role='admin')
);
create or replace function public.phase19_audit_write(p_group uuid,p_table text,p_op text,p_old jsonb,p_new jsonb)
returns void language plpgsql security invoker set search_path='' as $$
declare a text; k text;
begin
 if p_group is null then return; end if;
 select member_label into a from public.memberships where financial_group_id=p_group and user_id=auth.uid() limit 1;
 k:=coalesce(p_new->>'id',p_old->>'id',p_new->>'user_id',p_old->>'user_id',p_group::text);
 insert into public.audit_log(financial_group_id,actor_id,actor_label,table_name,operation,record_id,old_data,new_data)
 values(p_group,auth.uid(),a,p_table,p_op,k,p_old,p_new);
end $$;
revoke all on function public.phase19_audit_write(uuid,text,text,jsonb,jsonb) from public,anon,authenticated;
create or replace function public.phase19_audit_trigger()
returns trigger language plpgsql security definer set search_path='' as $$
declare a jsonb; b jsonb; ga uuid; gb uuid;
begin
 if tg_op<>'INSERT' then a:=to_jsonb(old)-'invite_code';ga:=(a->>'financial_group_id')::uuid; end if;
 if tg_op<>'DELETE' then b:=to_jsonb(new)-'invite_code';gb:=(b->>'financial_group_id')::uuid; end if;
 if tg_op='UPDATE' and ga is distinct from gb then
  perform public.phase19_audit_write(ga,tg_table_name,'DELETE',a,null);
  perform public.phase19_audit_write(gb,tg_table_name,'INSERT',null,b);
 else
  perform public.phase19_audit_write(coalesce(gb,ga),tg_table_name,tg_op,a,b);
 end if;
 if tg_op='DELETE' then return old; end if;return new;
end $$;
revoke all on function public.phase19_audit_trigger() from public,anon,authenticated;
do $$
declare t text;
begin
 foreach t in array array['transactions','memberships','family_invites','category_budgets','card_settings','credit_cards','wallet_movements','savings_goals','savings_movements'] loop
  execute format('drop trigger if exists phase19_audit on public.%I',t);
  execute format('create trigger phase19_audit after insert or update or delete on public.%I for each row execute function public.phase19_audit_trigger()',t);
 end loop;
end $$;

-- Backup JSON consistente por snapshot, administrador do próprio grupo.
-- Não exporta auth.users, tokens, senhas, códigos de convite ou bytes do Storage.
create or replace function public.phase19_backup(p_group uuid)
returns jsonb language plpgsql stable security definer set search_path='' as $$
declare result jsonb;
begin
 if auth.uid() is null or p_group is null or not exists(select 1 from public.memberships where financial_group_id=p_group and user_id=auth.uid() and role='admin') then raise exception 'Somente administrador exporta o backup'; end if;
 select jsonb_build_object('format','erp-familiar','schema_version',19,'generated_at',now(),'financial_group_id',p_group,'tables',jsonb_build_object(
 'transactions',coalesce((select jsonb_agg(to_jsonb(t) order by t.due_date,t.id) from public.transactions t where t.financial_group_id=p_group),'[]'::jsonb),
 'memberships',coalesce((select jsonb_agg(to_jsonb(t) order by t.user_id) from public.memberships t where t.financial_group_id=p_group),'[]'::jsonb),
 'family_invites',coalesce((select jsonb_agg(to_jsonb(t)-'invite_code' order by t.id) from public.family_invites t where t.financial_group_id=p_group),'[]'::jsonb),
 'category_budgets',coalesce((select jsonb_agg(to_jsonb(t) order by t.id) from public.category_budgets t where t.financial_group_id=p_group),'[]'::jsonb),
 'card_settings',coalesce((select jsonb_agg(to_jsonb(t)) from public.card_settings t where t.financial_group_id=p_group),'[]'::jsonb),
 'credit_cards',coalesce((select jsonb_agg(to_jsonb(t) order by t.id) from public.credit_cards t where t.financial_group_id=p_group),'[]'::jsonb),
 'wallet_movements',coalesce((select jsonb_agg(to_jsonb(t) order by t.movement_date,t.id) from public.wallet_movements t where t.financial_group_id=p_group),'[]'::jsonb),
 'savings_goals',coalesce((select jsonb_agg(to_jsonb(t) order by t.id) from public.savings_goals t where t.financial_group_id=p_group),'[]'::jsonb),
 'savings_movements',coalesce((select jsonb_agg(to_jsonb(t) order by t.movement_date,t.id) from public.savings_movements t where t.financial_group_id=p_group),'[]'::jsonb),
 'audit_log',coalesce((select jsonb_agg(to_jsonb(t) order by t.id) from public.audit_log t where t.financial_group_id=p_group),'[]'::jsonb)
 ),'limitations',jsonb_build_array('Arquivos do Storage não incluídos; referências preservadas','Contas de autenticação e segredos de convite não incluídos','Preferências pessoais de auth.user_metadata não incluídas','Sem restauração automática')) into result;
 return result;
end $$;
revoke all on function public.phase19_backup(uuid) from public,anon,authenticated;
grant execute on function public.phase19_backup(uuid) to authenticated;
do $$
begin
 if not exists(select 1 from pg_publication_tables where pubname='supabase_realtime' and schemaname='public' and tablename='credit_cards') then
  alter publication supabase_realtime add table public.credit_cards;
 end if;
end $$;
notify pgrst,'reload schema';
commit;
select tablename,rowsecurity from pg_tables where schemaname='public' and tablename in ('credit_cards','audit_log') order by tablename;
