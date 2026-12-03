-- Fase 36 Android: execute após 035. Não modifica registros ou funções web existentes.
begin;
create table if not exists public.android_invoice_operations(
 financial_group_id uuid not null,actor_id uuid not null,operation_id uuid not null,
 action text not null check(action in ('purchase','payment')),payload_hash bytea not null,
 result_id text not null,created_at timestamptz not null default now(),
 primary key(financial_group_id,actor_id,operation_id)
);
alter table public.android_invoice_operations enable row level security;
revoke all on public.android_invoice_operations from public,anon,authenticated;
create or replace function public.android_invoice_snapshot(p_group uuid)
returns jsonb language plpgsql stable security invoker set search_path='' as $$
declare m date:=date_trunc('month',now() at time zone 'America/Sao_Paulo')::date; result jsonb; n bigint;
begin
 if public.phase31_role(p_group) is null then raise exception using errcode='42501',message='Grupo não autorizado';end if;
 select count(*) into n from public.transactions t where t.financial_group_id=p_group and t.card_id is not null and t.card_reference_date is not null and t.type='expense' and (t.status='pending' or (t.status='paid' and t.due_date>=m-interval '5 months' and t.due_date<m+interval '7 months'));
 if n>5000 then return jsonb_build_object('group',p_group,'overflow',true,'rows','[]'::jsonb);end if;
 select jsonb_build_object('group',p_group,'overflow',false,'rows',coalesce(jsonb_agg(to_jsonb(x) order by x.due_date,x.id),'[]'::jsonb)) into result
 from (select t.id,t.financial_group_id,t.card_id,t.due_date,t.title,t.amount,t.status,t.installment_info,t.edit_revision from public.transactions t where t.financial_group_id=p_group and t.card_id is not null and t.card_reference_date is not null and t.type='expense' and (t.status='pending' or (t.status='paid' and t.due_date>=m-interval '5 months' and t.due_date<m+interval '7 months'))) x;
 return result;
end $$;
create or replace function public.android_card_purchase(p_group uuid,p_operation uuid,p_card uuid,p_revision bigint,p_title text,p_category text,p_date date,p_amount numeric,p_count integer)
returns jsonb language plpgsql security definer set search_path='' as $$
declare u uuid:=auth.uid(); c public.credit_cards%rowtype; rec public.android_invoice_operations%rowtype; h bytea; i integer; d date; author text;
begin
 perform public.phase15_role(p_group);
 if p_operation is null or p_card is null or p_revision is null or p_revision<0 or p_count is null or p_count not between 1 and 360
 or p_date is null or p_date not between date '2020-01-01' and date '2100-12-31'
 or p_amount is null or not(p_amount>0 and p_amount<=1000000000) or round(p_amount,2)<>p_amount
 or p_title is null or char_length(btrim(p_title)) not between 1 and 160 or p_category is null or char_length(btrim(p_category)) not between 1 and 100
 or btrim(p_title) in ('Salário Mensal Automático','VA Automático') or btrim(p_title) like 'Salário Automático - %' or btrim(p_title) like 'VA Automático - %'
 then raise exception using errcode='22023',message='Compra inválida';end if;
 h:=sha256(convert_to(jsonb_build_array(p_card,p_revision,btrim(p_title),btrim(p_category),p_date,round(p_amount,2),p_count)::text,'UTF8'));
 perform pg_advisory_xact_lock(hashtextextended(p_group::text,15));
 select * into rec from public.android_invoice_operations where financial_group_id=p_group and actor_id=u and operation_id=p_operation;
 if found then
  if rec.action<>'purchase' or rec.payload_hash is distinct from h then raise exception 'Identificador reutilizado';end if;
  return jsonb_build_object('operation_id',p_operation,'result','applied');end if;
 select * into c from public.credit_cards where financial_group_id=p_group and id=p_card for update;
 if not found or not c.active or c.closing_day is null or c.due_day is null or c.revision is distinct from p_revision then return jsonb_build_object('operation_id',p_operation,'result','conflict');end if;
 for i in 0..p_count-1 loop
  d:=public.phase15_invoice_date(p_date,c.closing_day,c.due_day,i);
  if exists(select 1 from public.wallet_movements where financial_group_id=p_group and card_id=p_card and kind='invoice_payment' and invoice_due=d) then return jsonb_build_object('operation_id',p_operation,'result','conflict');end if;
 end loop;
 select left(coalesce(nullif(btrim(auth.jwt()->'user_metadata'->>'full_name'),''),nullif(btrim(m.member_label),''),'Integrante'),120) into author from public.memberships m where m.financial_group_id=p_group and m.user_id=u;
 for i in 0..p_count-1 loop
  d:=public.phase15_invoice_date(p_date,c.closing_day,c.due_day,i);
  insert into public.transactions(financial_group_id,type,status,due_date,amount,title,category_name,wallet_name,auto_debit,created_by,created_by_name,card_id,card_reference_date,card_installment_offset,installment_series_id,installment_info)
  values(p_group,'expense','pending',d,p_amount,btrim(p_title),btrim(p_category),'Cartão de Crédito',false,u,author,p_card,p_date,i,case when p_count>1 then p_operation else null end,case when p_count>1 then (i+1)::text||'/'||p_count::text else null end);
 end loop;
 insert into public.android_invoice_operations values(p_group,u,p_operation,'purchase',h,p_operation::text,now());
 return jsonb_build_object('operation_id',p_operation,'result','applied');
end $$;
create or replace function public.android_pay_invoice(p_group uuid,p_operation uuid,p_card uuid,p_due date,p_expected_ids text[],p_amount numeric,p_receipt_path text)
returns jsonb language plpgsql security definer set search_path='' as $$
declare u uuid:=auth.uid(); rec public.android_invoice_operations%rowtype; h bytea; ids text[]; total numeric; saved uuid;
begin
 perform public.phase15_role(p_group);
 if p_operation is null or p_card is null or p_due is null or p_expected_ids is null or cardinality(p_expected_ids) not between 1 and 5000
 or p_amount is null or not(p_amount>0 and p_amount<=1000000000) or round(p_amount,2)<>p_amount
 or p_receipt_path is null or p_receipt_path not in ('phase15-'||p_operation||'.pdf','phase15-'||p_operation||'.jpg','phase15-'||p_operation||'.png','phase15-'||p_operation||'.webp') then raise exception using errcode='22023',message='Pagamento inválido';end if;
 h:=sha256(convert_to(jsonb_build_array(p_card,p_due,p_expected_ids,round(p_amount,2),p_receipt_path)::text,'UTF8'));
 perform pg_advisory_xact_lock(hashtextextended(p_group::text,15));
 select * into rec from public.android_invoice_operations where financial_group_id=p_group and actor_id=u and operation_id=p_operation;
 if found then
  if rec.action<>'payment' or rec.payload_hash is distinct from h then raise exception 'Identificador reutilizado';end if;
  return jsonb_build_object('operation_id',p_operation,'result','applied','movement_id',rec.result_id);end if;
 if not exists(select 1 from public.credit_cards where financial_group_id=p_group and id=p_card) or exists(select 1 from public.wallet_movements where financial_group_id=p_group and card_id=p_card and kind='invoice_payment' and invoice_due=p_due) then return jsonb_build_object('operation_id',p_operation,'result','conflict');end if;
 perform 1 from public.transactions where financial_group_id=p_group and card_id=p_card and card_reference_date is not null and due_date=p_due and status='pending' for update;
 select array_agg(id::text),sum(amount) into ids,total from public.transactions where financial_group_id=p_group and card_id=p_card and card_reference_date is not null and due_date=p_due and status='pending';
 if ids is null or cardinality(ids)<>cardinality(p_expected_ids) or not(ids @> p_expected_ids and p_expected_ids @> ids) or total is distinct from p_amount then return jsonb_build_object('operation_id',p_operation,'result','conflict');end if;
 if not exists(select 1 from storage.objects where bucket_id='receipts' and name=p_receipt_path and owner_id=u::text) then return jsonb_build_object('operation_id',p_operation,'result','needs_receipt');end if;
 saved:=public.phase19_pay_invoice(p_group,p_card,p_due,p_expected_ids,p_amount,p_receipt_path);
 insert into public.android_invoice_operations values(p_group,u,p_operation,'payment',h,saved::text,now());
 return jsonb_build_object('operation_id',p_operation,'result','applied','movement_id',saved);
end $$;
revoke all on function public.android_invoice_snapshot(uuid),public.android_card_purchase(uuid,uuid,uuid,bigint,text,text,date,numeric,integer),public.android_pay_invoice(uuid,uuid,uuid,date,text[],numeric,text) from public,anon,authenticated;
grant execute on function public.android_invoice_snapshot(uuid),public.android_card_purchase(uuid,uuid,uuid,bigint,text,text,date,numeric,integer),public.android_pay_invoice(uuid,uuid,uuid,date,text[],numeric,text) to authenticated;
notify pgrst,'reload schema';
commit;
select proname,prosecdef as security_definer,has_function_privilege('authenticated',oid,'EXECUTE') as authenticated_execute,not has_function_privilege('anon',oid,'EXECUTE') as anonymous_blocked from pg_proc where oid in (to_regprocedure('public.android_invoice_snapshot(uuid)'),to_regprocedure('public.android_card_purchase(uuid,uuid,uuid,bigint,text,text,date,numeric,integer)'),to_regprocedure('public.android_pay_invoice(uuid,uuid,uuid,date,text[],numeric,text)')) order by proname;
