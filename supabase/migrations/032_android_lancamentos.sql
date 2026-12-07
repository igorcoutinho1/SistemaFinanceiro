-- Android 1.2.0: execute depois da fase 31. Somente objetos novos.
begin;
create table if not exists public.android_create_receipts (
 financial_group_id uuid not null,
 actor_id uuid not null,
 operation_id uuid not null,
 payload_hash bytea not null,
 transaction_id text not null,
 created_at timestamptz not null default now(),
 primary key(financial_group_id,actor_id,operation_id)
);
alter table public.android_create_receipts enable row level security;
revoke all on public.android_create_receipts from public,anon,authenticated;
-- Recibo permanente: mesmo se o lançamento for editado/excluído, repetir a operação não o recria.
-- Sem FK de transação propositalmente; sem dados financeiros em texto no recibo.
create or replace function public.android_create_transaction(p_group uuid,p_operation uuid,p_type text,p_status text,p_due date,p_amount numeric,p_title text,p_category text,p_wallet text)
returns jsonb language plpgsql security definer set search_path='' as $$
declare u uuid:=auth.uid(); v_hash bytea; old_receipt public.android_create_receipts%rowtype;
 t public.transactions%rowtype; v_label text; v_id text;
begin
 perform public.phase15_role(p_group);
 if p_operation is null or p_type is null or p_type not in ('income','expense')
 or p_status is null or p_status not in ('pending','paid')
 or p_due is null or p_due not between date '2020-01-01' and date '2100-12-31'
 or p_amount is null or not (p_amount>0 and p_amount<=1000000000) or p_amount<>round(p_amount,2)
 or p_title is null or char_length(btrim(p_title)) not between 1 and 160
 or p_category is null or char_length(btrim(p_category)) not between 1 and 100
 or p_wallet is null or p_wallet not in ('Conta Principal','Vale Alimentação')
 or btrim(p_title) in ('Salário Mensal Automático','VA Automático')
 or btrim(p_title) like 'Salário Automático - %' or btrim(p_title) like 'VA Automático - %'
 then raise exception using errcode='22023',message='Lançamento avulso inválido';end if;
 v_hash:=sha256(convert_to(jsonb_build_array(p_type,p_status,p_due,round(p_amount,2),btrim(p_title),btrim(p_category),p_wallet)::text,'UTF8'));
 perform pg_advisory_xact_lock(hashtextextended(p_group::text,15));
 select * into old_receipt from public.android_create_receipts where financial_group_id=p_group and actor_id=u and operation_id=p_operation;
 if found then
  if old_receipt.payload_hash is distinct from v_hash then raise exception using errcode='22023',message='Identificador já utilizado com outros dados';end if;
  return jsonb_build_object('operation_id',p_operation,'transaction_id',old_receipt.transaction_id);
 end if;
 select left(coalesce(nullif(btrim(m.member_label),''),'Integrante'),120) into v_label
 from public.memberships m where m.financial_group_id=p_group and m.user_id=u;
 -- Usa tipos reais das colunas, inclusive se forem enums.
 t.type:=p_type;t.status:=p_status;
 insert into public.transactions(financial_group_id,type,status,due_date,amount,title,category_name,wallet_name,auto_debit,created_by,created_by_name)
 values(p_group,t.type,t.status,p_due,p_amount,btrim(p_title),btrim(p_category),p_wallet,false,u,v_label)
 returning id::text into v_id;
 insert into public.android_create_receipts(financial_group_id,actor_id,operation_id,payload_hash,transaction_id)
 values(p_group,u,p_operation,v_hash,v_id);
 return jsonb_build_object('operation_id',p_operation,'transaction_id',v_id);
end $$;
revoke all on function public.android_create_transaction(uuid,uuid,text,text,date,numeric,text,text,text) from public,anon,authenticated;
grant execute on function public.android_create_transaction(uuid,uuid,text,text,date,numeric,text,text,text) to authenticated;
notify pgrst,'reload schema';
commit;
select p.proname, p.prosecdef as security_definer,
 has_function_privilege('authenticated',p.oid,'EXECUTE') as authenticated_execute,
 has_function_privilege('anon',p.oid,'EXECUTE') as anon_execute
 from pg_proc p where p.oid=to_regprocedure('public.android_create_transaction(uuid,uuid,text,text,date,numeric,text,text,text)');
