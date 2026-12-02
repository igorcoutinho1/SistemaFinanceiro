-- Fase 30: preparar políticas. Tornar o bucket privado SOMENTE após testes no preview.
begin;
do $$begin
 if to_regprocedure('public.phase29_sync(uuid)') is null or to_regprocedure('public.phase29_pay_expense(uuid,text,bigint,text)') is null then raise exception 'Instale a Fase 29 primeiro';end if;
 if not exists(select 1 from storage.buckets where id='receipts') then raise exception 'Bucket receipts não encontrado';end if;
 if not exists(select 1 from pg_class where oid='storage.objects'::regclass and relrowsecurity) then raise exception 'RLS do Storage não está ativo';end if;
end $$;
create index if not exists phase30_receipt_reference on public.transactions(receipt_url,financial_group_id) where receipt_url is not null;
create index if not exists phase30_audit_old_receipt on public.audit_log((old_data->>'receipt_url'),financial_group_id) where table_name='transactions';
create index if not exists phase30_audit_new_receipt on public.audit_log((new_data->>'receipt_url'),financial_group_id) where table_name='transactions';
create or replace function public.phase30_can_read_receipt(p_path text)
returns boolean language sql stable security definer set search_path='' as $$
 select auth.uid() is not null
 and coalesce(p_path ~ '^[a-zA-Z0-9_-]{1,150}\.[a-zA-Z0-9]{1,12}$',false)
 and exists(
 select 1 from public.transactions t join public.memberships m
 on m.financial_group_id=t.financial_group_id and m.user_id=auth.uid() and m.role in ('admin','member')
 where t.receipt_url='https://bwohtlstxxbbinfqbjjm.supabase.co/storage/v1/object/public/receipts/'||p_path
 and not exists(select 1 from public.transactions x where x.receipt_url=t.receipt_url and x.financial_group_id is distinct from t.financial_group_id)
 and not exists(select 1 from public.audit_log a where a.table_name='transactions' and a.financial_group_id is distinct from t.financial_group_id and (a.old_data->>'receipt_url'=t.receipt_url or a.new_data->>'receipt_url'=t.receipt_url))
 )
$$;
create or replace function public.phase30_can_upload_receipt(p_path text)
returns boolean language sql stable security definer set search_path='' as $$
 select auth.uid() is not null
 and coalesce(p_path ~ '^phase(15|16|29)-[0-9a-f-]{36}\.(pdf|jpg|jpeg|png|webp)$',false)
 and exists(select 1 from public.memberships m where m.user_id=auth.uid() and m.role in ('admin','member'))
$$;
revoke all on function public.phase30_can_read_receipt(text),public.phase30_can_upload_receipt(text) from public,anon,authenticated;
grant execute on function public.phase30_can_read_receipt(text),public.phase30_can_upload_receipt(text) to anon,authenticated;
drop policy if exists phase30_receipts_select on storage.objects;
create policy phase30_receipts_select on storage.objects for select to authenticated
 using(bucket_id='receipts' and public.phase30_can_read_receipt(name));
drop policy if exists phase30_receipts_select_guard on storage.objects;
create policy phase30_receipts_select_guard on storage.objects as restrictive for select to public
 using(bucket_id is distinct from 'receipts' or public.phase30_can_read_receipt(name));
drop policy if exists phase30_receipts_insert on storage.objects;
create policy phase30_receipts_insert on storage.objects for insert to authenticated
 with check(bucket_id='receipts' and public.phase30_can_upload_receipt(name) and owner_id=auth.uid()::text);
drop policy if exists phase30_receipts_insert_guard on storage.objects;
create policy phase30_receipts_insert_guard on storage.objects as restrictive for insert to public
 with check(bucket_id is distinct from 'receipts' or (public.phase30_can_upload_receipt(name) and owner_id=auth.uid()::text));
drop policy if exists phase30_receipts_update_guard on storage.objects;
create policy phase30_receipts_update_guard on storage.objects as restrictive for update to public
 using(bucket_id is distinct from 'receipts') with check(bucket_id is distinct from 'receipts');
drop policy if exists phase30_receipts_delete_guard on storage.objects;
create policy phase30_receipts_delete_guard on storage.objects as restrictive for delete to public
 using(bucket_id is distinct from 'receipts');
create or replace function public.phase30_receipt_assignment()
returns trigger language plpgsql security definer set search_path='' as $$
declare path text; prefix constant text:='https://bwohtlstxxbbinfqbjjm.supabase.co/storage/v1/object/public/receipts/';
begin
 if auth.uid() is null or new.receipt_url is null then return new;end if;
 if tg_op='UPDATE' then
  if new.receipt_url is not distinct from old.receipt_url and new.financial_group_id is not distinct from old.financial_group_id then return new;end if;
 end if;
 perform public.phase15_role(new.financial_group_id);
 if left(new.receipt_url,length(prefix))<>prefix then raise exception 'Comprovante inválido';end if;
 path:=substr(new.receipt_url,length(prefix)+1);
 if path !~ '^[a-zA-Z0-9_-]{1,150}\.[a-zA-Z0-9]{1,12}$' then raise exception 'Caminho de comprovante inválido';end if;
 perform pg_advisory_xact_lock(hashtextextended(path,30));
 if not exists(select 1 from storage.objects o where o.bucket_id='receipts' and o.name=path and o.owner_id=auth.uid()::text) then raise exception 'Arquivo não pertence ao usuário';end if;
 if exists(select 1 from public.transactions t where t.receipt_url=new.receipt_url and t.financial_group_id is distinct from new.financial_group_id) then raise exception 'Comprovante pertence a outra família';end if;
 if exists(select 1 from public.audit_log a where a.table_name='transactions' and a.financial_group_id is distinct from new.financial_group_id and (a.old_data->>'receipt_url'=new.receipt_url or a.new_data->>'receipt_url'=new.receipt_url)) then raise exception 'Comprovante já associado a outra família';end if;
 return new;
end $$;
revoke all on function public.phase30_receipt_assignment() from public,anon,authenticated;
drop trigger if exists phase30_receipt_assignment on public.transactions;
create trigger phase30_receipt_assignment before insert or update on public.transactions for each row execute function public.phase30_receipt_assignment();
notify pgrst,'reload schema';
commit;
select policyname,cmd,permissive from pg_policies where schemaname='storage' and tablename='objects' and policyname like 'phase30_%' order by policyname;
