-- Fase 28: assinatura de mudanças, sem alterar lançamentos nem instalar gatilhos novos.
begin;
create or replace function public.phase28_sync_stamp(p_group uuid)
returns jsonb language plpgsql security definer set search_path='' as $$
declare r text; result jsonb;
begin
 r:=public.phase15_role(p_group);
 select jsonb_build_object(
 'finance', (select jsonb_build_array(count(*),coalesce(max(id),0)) from public.audit_log where financial_group_id=p_group),
 'notifications', (select md5(coalesce(string_agg(md5(to_jsonb(n)::text),'' order by n.id),'')) from public.family_notifications n where n.financial_group_id=p_group and n.recipient_id=auth.uid()),
 'day',(now() at time zone 'America/Sao_Paulo')::date
 ) into result;
 return result;
end $$;
revoke all on function public.phase28_sync_stamp(uuid) from public,anon,authenticated;
grant execute on function public.phase28_sync_stamp(uuid) to authenticated;
notify pgrst,'reload schema';
commit;
select proname from pg_proc where pronamespace='public'::regnamespace and proname='phase28_sync_stamp';
