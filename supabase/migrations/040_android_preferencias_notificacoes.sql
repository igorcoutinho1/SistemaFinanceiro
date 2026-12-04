-- Android 1.8.1: preferências compartilhadas sem Firebase.
-- Executar após 039. Não modifica as tabelas, canais ou políticas existentes.
begin;
create or replace function public.android_reminder_preferences(p_expected jsonb default null,p_value jsonb default null)
returns jsonb language plpgsql security definer set search_path='' as $$
declare u uuid:=auth.uid(); pref public.notification_preferences%rowtype; current_value jsonb; k text; h integer; saved boolean:=false;
begin
 if u is null then raise exception using errcode='42501',message='Sessão inválida';end if;
 if (p_expected is null) <> (p_value is null) then raise exception using errcode='22023',message='Dados incompletos';end if;
 if p_value is not null then
  if jsonb_typeof(p_value)<>'object' or jsonb_typeof(p_expected)<>'object' then raise exception using errcode='22023',message='Preferências inválidas';end if;
  foreach k in array array['due5','due3','due0','overdue','invoices'] loop
   if jsonb_typeof(p_value->k) is distinct from 'boolean' then raise exception using errcode='22023',message='Preferência inválida';end if;
  end loop;
  if jsonb_typeof(p_value->'reminder_hour') is distinct from 'number' or (p_value->>'reminder_hour') !~ '^([0-9]|1[0-9]|2[0-3])$' then
   raise exception using errcode='22023',message='Horário inválido';
  end if;
  h:=(p_value->>'reminder_hour')::integer;
 end if;
 insert into public.notification_preferences(user_id) values(u) on conflict do nothing;
 select * into strict pref from public.notification_preferences where user_id=u for update;
 current_value:=jsonb_build_object('due5',pref.due5,'due3',pref.due3,'due0',pref.due0,'overdue',pref.overdue,'invoices',pref.invoices,'reminder_hour',pref.reminder_hour);
 if p_value is not null and current_value=p_expected then
  update public.notification_preferences set due5=(p_value->>'due5')::boolean,due3=(p_value->>'due3')::boolean,due0=(p_value->>'due0')::boolean,
   overdue=(p_value->>'overdue')::boolean,invoices=(p_value->>'invoices')::boolean,reminder_hour=h,updated_at=now() where user_id=u
   returning * into pref;
  current_value:=jsonb_build_object('due5',pref.due5,'due3',pref.due3,'due0',pref.due0,'overdue',pref.overdue,'invoices',pref.invoices,'reminder_hour',pref.reminder_hour);
  saved:=true;
 end if;
 return jsonb_build_object('user',u,'preferences',current_value,'saved',saved);
end $$;
revoke all on function public.android_reminder_preferences(jsonb,jsonb) from public,anon,authenticated;
grant execute on function public.android_reminder_preferences(jsonb,jsonb) to authenticated;
notify pgrst,'reload schema';
commit;
