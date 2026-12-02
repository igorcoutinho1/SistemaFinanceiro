-- Fase 29: execute após a fase 28. Não altera lançamentos existentes.
begin;
-- Um único snapshot por ciclo; se o vínculo mudou, não devolve dados do grupo.
create or replace function public.phase29_sync(p_group uuid)
returns jsonb language sql stable security definer set search_path='' as $$
 select coalesce((
 select jsonb_build_object('role',m.role::text,'stamp',jsonb_build_object(
 'finance',(select jsonb_build_array(count(*),coalesce(max(a.id),0)) from public.audit_log a where a.financial_group_id=p_group),
 'notifications',(select md5(coalesce(string_agg(md5(jsonb_build_array(n.id,n.read_at,n.dispatched_at,n.delivery_result)::text),'' order by n.id),'')) from public.family_notifications n where n.financial_group_id=p_group and n.recipient_id=auth.uid()),
 'day',(now() at time zone 'America/Sao_Paulo')::date))
 from public.memberships m where m.user_id=auth.uid() and m.financial_group_id=p_group and m.role in ('admin','member') limit 1
 ),jsonb_build_object('role',null,'stamp',null))
$$;
-- Exclusão de membro por RPC, sem permitir remover administrador ou a si mesmo.
create or replace function public.phase29_remove_member(p_group uuid,p_user uuid)
returns boolean language plpgsql security definer set search_path='' as $$
declare n integer;
begin
 if public.phase15_role(p_group)<>'admin' or p_user is null or p_user=auth.uid() then raise exception 'Operação não autorizada';end if;
 delete from public.memberships where financial_group_id=p_group and user_id=p_user and role='member';
 get diagnostics n=row_count;
 return n=1;
end $$;
-- Baixa de despesa avulsa: revisão otimista, arquivo do próprio usuário e vínculo.
-- Mantém a possibilidade preexistente de membros registrarem pagamentos da família.
create or replace function public.phase29_pay_expense(p_group uuid,p_id text,p_revision bigint,p_path text)
returns bigint language plpgsql security definer set search_path='' as $$
declare t public.transactions%rowtype; rev bigint;
begin
 perform public.phase15_role(p_group);
 if p_id is null or p_revision is null or p_path is null or p_path !~ '^phase29-[0-9a-f-]{36}\.(pdf|jpg|png|webp)$' then raise exception 'Dados do pagamento inválidos';end if;
 perform pg_advisory_xact_lock(hashtextextended(p_group::text,15));
 select * into t from public.transactions where financial_group_id=p_group and id::text=p_id for update;
 if not found or t.type is distinct from 'expense' or t.status is distinct from 'pending' or t.card_reference_date is not null or t.edit_revision is distinct from p_revision then raise exception 'Lançamento alterado ou não disponível para pagamento';end if;
 if not exists(select 1 from storage.objects o where o.bucket_id='receipts' and o.name=p_path and o.owner_id=auth.uid()::text) then raise exception 'Comprovante sem autorização';end if;
 update public.transactions set status='paid',receipt_url='https://bwohtlstxxbbinfqbjjm.supabase.co/storage/v1/object/public/receipts/'||p_path
 where financial_group_id=p_group and id=t.id returning edit_revision into rev;
 return rev;
end $$;
-- Protege também chamadas diretas antigas que tentem associar um arquivo de terceiro.
create or replace function public.phase29_receipt_guard()
returns trigger language plpgsql security invoker set search_path='' as $$
declare path text; prefix constant text:='https://bwohtlstxxbbinfqbjjm.supabase.co/storage/v1/object/public/receipts/';
begin
 if current_user='authenticated' and new.receipt_url is not null then
  if tg_op='UPDATE' then
   if new.receipt_url is not distinct from old.receipt_url then return new;end if;
  end if;
  if left(new.receipt_url,length(prefix))<>prefix then raise exception 'Endereço de comprovante inválido';end if;
  path:=substr(new.receipt_url,length(prefix)+1);
  if path !~ '^[a-zA-Z0-9_-]{1,150}\.(pdf|jpg|jpeg|png|webp)$' then raise exception 'Nome de comprovante inválido';end if;
  if not public.phase29_owns_receipt(path) then raise exception 'Comprovante sem autorização';end if;
 end if;
 return new;
end $$;
create or replace function public.phase29_owns_receipt(p_path text)
returns boolean language sql stable security definer set search_path='' as $$
 select auth.uid() is not null and exists(select 1 from storage.objects o where o.bucket_id='receipts' and o.name=p_path and o.owner_id=auth.uid()::text)
$$;
revoke all on function public.phase29_owns_receipt(text),public.phase29_receipt_guard() from public,anon,authenticated;
grant execute on function public.phase29_owns_receipt(text) to authenticated;
drop trigger if exists phase29_receipt_guard on public.transactions;
create trigger phase29_receipt_guard before insert or update on public.transactions for each row execute function public.phase29_receipt_guard();
create or replace function public.phase20_claim()
returns setof uuid language plpgsql security definer set search_path='' as $$
begin
 -- Resultado indeterminado: não reenviar automaticamente, pode já ter sido entregue.
 update public.family_notifications set delivery_result='Resultado indeterminado: processamento interrompido' where delivery_result='em processamento' and dispatched_at<now()-interval '10 minutes';
 update public.family_notifications set dispatched_at=now(),delivery_result='expirado' where dispatched_at is null and created_at<now()-interval '1 day';
 return query with picked as (
 select n.id from public.family_notifications n where n.dispatched_at is null order by n.created_at,n.id limit 20 for update skip locked
 ) update public.family_notifications n set dispatched_at=now(),delivery_result='em processamento' from picked where n.id=picked.id returning n.id;
end $$;

revoke all on function public.phase20_claim() from public,anon,authenticated;
grant execute on function public.phase20_claim() to service_role;
revoke all on function public.phase29_sync(uuid),public.phase29_remove_member(uuid,uuid),public.phase29_pay_expense(uuid,text,bigint,text) from public,anon,authenticated;
grant execute on function public.phase29_sync(uuid),public.phase29_remove_member(uuid,uuid),public.phase29_pay_expense(uuid,text,bigint,text) to authenticated;
notify pgrst,'reload schema';
commit;
select proname from pg_proc where pronamespace='public'::regnamespace and proname in ('phase29_sync','phase29_remove_member','phase29_pay_expense','phase29_receipt_guard') order by proname;
