-- Execute após 040, com backup e homologação em ambiente de teste. Não altera tabelas nem a RPC legada.
begin;
do $$
begin
 if to_regprocedure('public.phase29_pay_expense(uuid,text,bigint,text)') is null
 or to_regprocedure('public.phase30_receipt_assignment()') is null
 or to_regprocedure('public.phase15_role(uuid)') is null then
   raise exception 'Pré-requisitos de pagamento e comprovantes ausentes';
 end if;
end $$;
create or replace function public.phase41_payment_ready(p_group uuid)
returns boolean language plpgsql security definer set search_path='' as $$
begin
 perform public.phase15_role(p_group);
 return true;
end $$;
create or replace function public.phase41_pay_expense(p_group uuid,p_id text,p_revision bigint,p_path text,p_amount numeric)
returns bigint language plpgsql security definer set search_path='' as $$
declare t public.transactions%rowtype; rev bigint; r text; v_url text;
begin
 r:=public.phase15_role(p_group);
 if p_id is null or p_revision is null or p_revision<0 or p_path is null
 or p_path !~ '^phase29-[0-9a-f-]{36}\.(pdf|jpg|png|webp)$'
 or p_amount is null or not (p_amount>0 and p_amount<=1000000000) or p_amount<>round(p_amount,2)
 then raise exception 'Dados do pagamento inválidos'; end if;
 perform pg_advisory_xact_lock(hashtextextended(p_group::text,15));
 select * into t from public.transactions where financial_group_id=p_group and id::text=p_id for update;
 if not found or t.type is distinct from 'expense' or t.status is distinct from 'pending'
 or t.card_reference_date is not null or t.card_id is not null or t.edit_revision is distinct from p_revision
 then raise exception 'Lançamento alterado ou não disponível para pagamento'; end if;
 if p_amount is distinct from t.amount and r<>'admin' and t.created_by is distinct from auth.uid()
 then raise exception 'Somente administrador ou autor pode corrigir o valor'; end if;
 if not exists(select 1 from storage.objects o where o.bucket_id='receipts' and o.name=p_path and o.owner_id=auth.uid()::text)
 then raise exception 'Comprovante sem autorização'; end if;
 v_url:='https://bwohtlstxxbbinfqbjjm.supabase.co/storage/v1/object/public/receipts/'||p_path;
 perform pg_advisory_xact_lock(hashtextextended(p_path,30));
 if exists(select 1 from public.transactions x where x.receipt_url=v_url)
 then raise exception 'Comprovante já utilizado'; end if;
 -- Uma única ocorrência; triggers existentes cuidam de revisão, auditoria, vínculo e autorização.
 update public.transactions set amount=p_amount,status='paid',receipt_url=v_url
 where financial_group_id=p_group and id=t.id returning edit_revision into rev;
 return rev;
end $$;
revoke all on function public.phase41_payment_ready(uuid),public.phase41_pay_expense(uuid,text,bigint,text,numeric) from public,anon,authenticated;
grant execute on function public.phase41_payment_ready(uuid),public.phase41_pay_expense(uuid,text,bigint,text,numeric) to authenticated;
notify pgrst,'reload schema';
commit;
