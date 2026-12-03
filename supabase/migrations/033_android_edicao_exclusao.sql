-- Fase 33 Android: após 032. Apenas tabela privada e RPC nova; usa os editores web existentes.
begin;
create table if not exists public.android_mutation_receipts (
 financial_group_id uuid not null, actor_id uuid not null, operation_id uuid not null,
 payload_hash bytea not null, transaction_id text not null, action text not null check(action in ('edit','delete')),
 created_at timestamptz not null default now(), primary key(financial_group_id,actor_id,operation_id)
);
alter table public.android_mutation_receipts enable row level security;
revoke all on public.android_mutation_receipts from public,anon,authenticated;
create or replace function public.android_mutate_transaction(p_group uuid,p_operation uuid,p_id text,p_revision bigint,p_action text,
 p_title text,p_amount numeric,p_date date,p_category text,p_wallet text)
returns jsonb language plpgsql security definer set search_path='' as $$
declare u uuid:=auth.uid(); r text; t public.transactions%rowtype; h bytea; receipt public.android_mutation_receipts%rowtype; n integer; rev bigint;
begin
 r:=public.phase15_role(p_group);
 if p_operation is null or p_id is null or char_length(p_id) not between 1 and 100 or p_revision is null or p_revision<0
 or p_action is null or p_action not in ('edit','delete') then raise exception using errcode='22023',message='Operação inválida';end if;
 if p_action='edit' and (p_title is null or char_length(btrim(p_title)) not between 1 and 160
 or p_amount is null or not(p_amount>0 and p_amount<=1000000000) or p_amount<>round(p_amount,2)
 or p_date is null or p_date not between date '2020-01-01' and date '2100-12-31'
 or p_category is null or char_length(btrim(p_category)) not between 1 and 100
 or p_wallet is null or p_wallet not in ('Conta Principal','Vale Alimentação')
 or btrim(p_title) in ('Salário Mensal Automático','VA Automático') or btrim(p_title) like 'Salário Automático - %' or btrim(p_title) like 'VA Automático - %')
 then raise exception using errcode='22023',message='Dados inválidos';end if;
 if p_action='delete' and (p_title is not null or p_amount is not null or p_date is not null or p_category is not null or p_wallet is not null)
 then raise exception using errcode='22023',message='Exclusão inválida';end if;
 h:=sha256(convert_to(jsonb_build_array(p_id,p_revision,p_action,btrim(p_title),round(p_amount,2),p_date,btrim(p_category),p_wallet)::text,'UTF8'));
 perform pg_advisory_xact_lock(hashtextextended(p_group::text,15));
 select * into receipt from public.android_mutation_receipts where financial_group_id=p_group and actor_id=u and operation_id=p_operation;
 if found then
  if receipt.payload_hash is distinct from h then raise exception using errcode='22023',message='Identificador reutilizado';end if;
  return jsonb_build_object('operation_id',p_operation,'transaction_id',receipt.transaction_id,'result','applied');
 end if;
 select * into t from public.transactions where financial_group_id=p_group and id::text=p_id for update;
 if not found then return jsonb_build_object('operation_id',p_operation,'transaction_id',p_id,'result','conflict');end if;
 if t.card_reference_date is not null or t.card_id is not null or t.installment_series_id is not null
 or nullif(btrim(t.installment_info),'') is not null or t.recurrence_id is not null or coalesce(t.auto_debit,false)
 or t.receipt_url is not null or t.type is null or t.type not in ('income','expense') or t.status is null or t.status not in ('pending','paid')
 or t.wallet_name is null or t.wallet_name not in ('Conta Principal','Vale Alimentação')
 or t.title in ('Salário Mensal Automático','VA Automático') or t.title like 'Salário Automático - %' or t.title like 'VA Automático - %'
 then return jsonb_build_object('operation_id',p_operation,'transaction_id',p_id,'result','denied');end if;
 if (p_action='edit' and r<>'admin' and (t.created_by is distinct from u or t.status is distinct from 'pending'))
 or (p_action='delete' and not coalesce(public.phase26_allowed(t,r),false))
 then return jsonb_build_object('operation_id',p_operation,'transaction_id',p_id,'result','denied');end if;
 if t.edit_revision is distinct from p_revision then return jsonb_build_object('operation_id',p_operation,'transaction_id',p_id,'result','conflict');end if;
 if p_action='edit' then
  rev:=public.phase16_edit(p_group,p_id,p_revision,p_title,p_amount,p_date,p_category,p_wallet);
  if rev is null then raise exception 'Edição não confirmada';end if;
 else
  n:=public.phase18_delete(p_group,p_id,'single',jsonb_build_array(jsonb_build_object('id',p_id,'revision',p_revision)));
  if n<>1 then raise exception 'Exclusão não confirmada';end if;
 end if;
 insert into public.android_mutation_receipts(financial_group_id,actor_id,operation_id,payload_hash,transaction_id,action)
 values(p_group,u,p_operation,h,p_id,p_action);
 return jsonb_build_object('operation_id',p_operation,'transaction_id',p_id,'result','applied');
end $$;
revoke all on function public.android_mutate_transaction(uuid,uuid,text,bigint,text,text,numeric,date,text,text) from public,anon,authenticated;
grant execute on function public.android_mutate_transaction(uuid,uuid,text,bigint,text,text,numeric,date,text,text) to authenticated;
notify pgrst,'reload schema';
commit;
select proname,prosecdef as security_definer,has_function_privilege('authenticated',oid,'EXECUTE') as authenticated_execute,
 has_function_privilege('anon',oid,'EXECUTE') as anon_execute from pg_proc
 where oid=to_regprocedure('public.android_mutate_transaction(uuid,uuid,text,bigint,text,text,numeric,date,text,text)');
