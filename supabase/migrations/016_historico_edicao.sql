-- Fase 16. Execute somente depois da migração 015.
begin;
alter table public.transactions add column if not exists edit_revision bigint not null default 0;
create index if not exists phase16_history_idx on public.transactions(financial_group_id,due_date desc,id desc);

-- Toda atualização invalida versões abertas, inclusive automações e liquidações.
-- Correções financeiras passam pela RPC autorizada; status e baixa antiga continuam compatíveis.
create or replace function public.phase16_guard()
returns trigger language plpgsql security invoker set search_path='' as $$
begin
 if current_user in ('authenticated','anon') then
  if new.title is distinct from old.title or new.amount is distinct from old.amount
  or new.due_date is distinct from old.due_date or new.category_name is distinct from old.category_name
  or new.wallet_name is distinct from old.wallet_name or new.type is distinct from old.type
  or new.financial_group_id is distinct from old.financial_group_id or new.created_by is distinct from old.created_by
  or new.created_by_name is distinct from old.created_by_name or new.id is distinct from old.id
  or new.auto_debit is distinct from old.auto_debit or new.installment_info is distinct from old.installment_info
  or new.card_reference_date is distinct from old.card_reference_date
  or new.card_installment_offset is distinct from old.card_installment_offset then
   raise exception 'Utilize o editor autorizado';
  end if;
  if new.receipt_url is distinct from old.receipt_url and not (
    old.status='pending' and new.status='paid' and new.receipt_url is not null
  ) then raise exception 'Utilize a gestão de comprovantes'; end if;
 end if;
 new.edit_revision := old.edit_revision+1;
 return new;
end $$;
drop trigger if exists phase16_guard on public.transactions;
create trigger phase16_guard before update on public.transactions for each row execute function public.phase16_guard();
revoke all on function public.phase16_guard() from public,anon,authenticated;

-- Consulta literal parametrizada, RLS ativo, 50 resultados + indicador da próxima página.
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
 or strpos(lower(coalesce(t.wallet_name,'')),lower(p_term))>0))
 or (p_amount is not null and t.amount=p_amount))
 order by t.due_date desc nulls last,t.id desc limit 51 offset p_offset;
end $$;

create or replace function public.phase16_edit(p_group uuid,p_id text,p_revision bigint,p_title text,p_amount numeric,p_date date,p_category text,p_wallet text)
returns bigint language plpgsql security definer set search_path='' as $$
declare t public.transactions%rowtype; r text; v_revision bigint;
begin
 r:=public.phase15_role(p_group);
 if p_id is null or p_revision is null or p_title is null or char_length(btrim(p_title)) not between 1 and 200
 or p_category is null or char_length(btrim(p_category)) not between 1 and 100
 or p_amount is null or not (p_amount>0 and p_amount<=1000000000) or p_amount<>round(p_amount,2)
 or p_date is null or p_date not between date '2020-01-01' and date '2100-12-31'
 or p_wallet is null or p_wallet not in ('Conta Principal','Vale Alimentação','Cartão de Crédito','Reserva')
 then raise exception 'Dados inválidos'; end if;
 perform pg_advisory_xact_lock(hashtextextended(p_group::text,15));
 select * into t from public.transactions where financial_group_id=p_group and id::text=p_id for update;
 if not found then raise exception 'Lançamento não encontrado'; end if;
 if r<>'admin' and (t.created_by is distinct from auth.uid() or t.status is distinct from 'pending') then raise exception 'Membro só pode editar os próprios lançamentos pendentes'; end if;
 if t.edit_revision is distinct from p_revision then raise exception 'Lançamento alterado. Abra novamente o editor'; end if;
 if t.card_reference_date is not null then
  if t.status is distinct from 'pending' then raise exception 'Compra liquidada em fatura não pode ser editada'; end if;
  if p_date is distinct from t.due_date or p_wallet is distinct from t.wallet_name then raise exception 'Data e carteira seguem o ciclo da fatura'; end if;
 elsif p_wallet is distinct from t.wallet_name and p_wallet='Cartão de Crédito' then
  raise exception 'Para mudar para cartão, crie uma compra pelo fluxo de fatura';
 end if;
 -- Preserva chaves da automação para evitar duplicatas.
 if t.type='income' and (t.title in ('Salário Mensal Automático','VA Automático') or t.title like 'Salário Automático - %' or t.title like 'VA Automático - %') then
  if btrim(p_title) is distinct from t.title or p_date is distinct from t.due_date
  or btrim(p_category) is distinct from t.category_name or p_wallet is distinct from t.wallet_name then
   raise exception 'Receita automática: apenas o valor pode ser corrigido';
  end if;
 end if;
 update public.transactions set title=btrim(p_title),amount=p_amount,due_date=p_date,category_name=btrim(p_category),wallet_name=p_wallet
 where financial_group_id=p_group and id=t.id returning edit_revision into v_revision;
 return v_revision;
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
  select * into w from public.wallet_movements where financial_group_id=p_group and kind='invoice_payment' and invoice_due=t.due_date for update;
  if not found then raise exception 'Pagamento da fatura não encontrado'; end if;
  update public.wallet_movements set receipt_path=p_path where id=w.id;
  update public.transactions set receipt_url=v_url where financial_group_id=p_group and card_reference_date is not null and due_date=t.due_date and status='paid';
  select edit_revision into v_revision from public.transactions where id=t.id;
 else
  update public.transactions set receipt_url=v_url where financial_group_id=p_group and id=t.id returning edit_revision into v_revision;
 end if;
 return v_revision;
end $$;

revoke all on function public.phase16_search(uuid,text,numeric,text,text,integer),public.phase16_edit(uuid,text,bigint,text,numeric,date,text,text),public.phase16_receipt(uuid,text,bigint,text) from public,anon,authenticated;
grant execute on function public.phase16_search(uuid,text,numeric,text,text,integer),public.phase16_edit(uuid,text,bigint,text,numeric,date,text,text),public.phase16_receipt(uuid,text,bigint,text) to authenticated;
notify pgrst,'reload schema';
commit;
select column_name,data_type,column_default from information_schema.columns
where table_schema='public' and table_name='transactions' and column_name='edit_revision';
