-- Fase 35: cartões Android. Execute após 034. Não altera registros existentes.
begin;
create or replace function public.android_card_snapshot(p_group uuid)
returns jsonb language plpgsql stable security invoker set search_path='' as $$
declare result jsonb;
begin
 if auth.uid() is null or public.phase31_role(p_group) is null then
  raise exception using errcode='42501',message='Grupo não autorizado';
 end if;
 select jsonb_build_object('group',p_group,'overview',public.phase24_overview(p_group),
 'cards',coalesce((select jsonb_agg(jsonb_build_object('id',c.id,'financial_group_id',c.financial_group_id,'bank_name',c.bank_name,'card_name',c.card_name,'closing_day',c.closing_day,'due_day',c.due_day,'active',c.active,'revision',c.revision,'credit_limit',c.credit_limit,'alert_percent',c.alert_percent) order by c.bank_name,c.card_name,c.id)
 from public.credit_cards c where c.financial_group_id=p_group),'[]'::jsonb)) into result;
 return result;
end $$;
revoke all on function public.android_card_snapshot(uuid) from public,anon,authenticated;
grant execute on function public.android_card_snapshot(uuid) to authenticated;
create table if not exists public.android_card_receipts (
 financial_group_id uuid not null,actor_id uuid not null,operation_id uuid not null,
 payload_hash bytea not null,card_id uuid not null,created_at timestamptz not null default now(),
 primary key(financial_group_id,actor_id,operation_id)
);
alter table public.android_card_receipts enable row level security;
revoke all on public.android_card_receipts from public,anon,authenticated;
create or replace function public.android_save_card(p_group uuid,p_operation uuid,p_id uuid,p_revision bigint,p_bank text,p_name text,p_close integer,p_due integer,p_active boolean,p_limit numeric,p_alert integer)
returns jsonb language plpgsql security definer set search_path='' as $$
declare u uuid:=auth.uid(); r text; h bytea; rec public.android_card_receipts%rowtype; c public.credit_cards%rowtype; saved uuid;
begin
 r:=public.phase15_role(p_group);
 if p_operation is null or p_id is null or (p_revision is not null and p_revision<0) then raise exception using errcode='22023',message='Identificador inválido';end if;
 if r is distinct from 'admin' then return jsonb_build_object('operation_id',p_operation,'result','denied');end if;
 h:=sha256(convert_to(jsonb_build_array(p_id,p_revision,btrim(p_bank),btrim(p_name),p_close,p_due,p_active,round(p_limit,2),p_alert)::text,'UTF8'));
 perform pg_advisory_xact_lock(hashtextextended(p_group::text,15));
 select * into rec from public.android_card_receipts where financial_group_id=p_group and actor_id=u and operation_id=p_operation;
 if found then
  if rec.payload_hash is distinct from h then raise exception using errcode='22023',message='Identificador reutilizado';end if;
  return jsonb_build_object('operation_id',p_operation,'result','applied','card_id',rec.card_id);
 end if;
 select * into c from public.credit_cards where financial_group_id=p_group and id=p_id for update;
 if found then
  if p_revision is null or c.revision is distinct from p_revision then return jsonb_build_object('operation_id',p_operation,'result','conflict');end if;
 elsif p_revision is not null then return jsonb_build_object('operation_id',p_operation,'result','conflict');
 end if;
 saved:=public.phase24_save_card(p_group,p_id,p_revision,p_bank,p_name,p_close,p_due,p_active,p_limit,p_alert);
 if saved is distinct from p_id then raise exception 'Cartão não confirmado';end if;
 insert into public.android_card_receipts(financial_group_id,actor_id,operation_id,payload_hash,card_id) values(p_group,u,p_operation,h,saved);
 return jsonb_build_object('operation_id',p_operation,'result','applied','card_id',saved);
end $$;
revoke all on function public.android_save_card(uuid,uuid,uuid,bigint,text,text,integer,integer,boolean,numeric,integer) from public,anon,authenticated;
grant execute on function public.android_save_card(uuid,uuid,uuid,bigint,text,text,integer,integer,boolean,numeric,integer) to authenticated;
notify pgrst,'reload schema';
commit;
select proname,prosecdef as security_definer,has_function_privilege('authenticated',oid,'EXECUTE') as authenticated_execute,
not has_function_privilege('anon',oid,'EXECUTE') as anonymous_blocked
from pg_proc where oid in (to_regprocedure('public.android_card_snapshot(uuid)'),to_regprocedure('public.android_save_card(uuid,uuid,uuid,bigint,text,text,integer,integer,boolean,numeric,integer)')) order by proname;
