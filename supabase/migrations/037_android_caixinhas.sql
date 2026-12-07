-- Fase 37: caixinhas Android. Execute após 036. Reutiliza as funções da fase 17.
begin;
create table if not exists public.android_goal_operations(
 financial_group_id uuid not null,actor_id uuid not null,operation_id uuid not null,
 payload_hash bytea not null,goal_id uuid not null,action text not null check(action in ('save','archive','move')),
 created_at timestamptz not null default now(),primary key(financial_group_id,actor_id,operation_id)
);
alter table public.android_goal_operations enable row level security;
revoke all on public.android_goal_operations from public,anon,authenticated;
create or replace function public.android_goal_snapshot(p_group uuid)
returns jsonb language plpgsql stable security invoker set search_path='' as $$
declare s jsonb; h jsonb; n bigint;
begin
 if public.phase31_role(p_group) is null then raise exception using errcode='42501',message='Grupo não autorizado';end if;
 s:=public.phase17_snapshot(p_group);
 select count(*) into n from public.savings_movements where financial_group_id=p_group;
 select coalesce(jsonb_agg(to_jsonb(x) order by x.created_at desc,x.id desc),'[]'::jsonb) into h
 from (select id,financial_group_id,goal_id,kind,wallet_name,amount,movement_date,created_by,created_at
 from public.savings_movements where financial_group_id=p_group order by created_at desc,id desc limit 300) x;
 return s||jsonb_build_object('group',p_group,'history',h,'history_count',n);
end $$;
create or replace function public.android_goal_operation(p_group uuid,p_operation uuid,p_action text,p_goal uuid,p_revision bigint,p_title text,p_target numeric,p_date date,p_archived boolean,p_kind text,p_wallet text,p_amount numeric)
returns jsonb language plpgsql security definer set search_path='' as $$
declare u uuid:=auth.uid(); r text; h bytea; rec public.android_goal_operations%rowtype; g public.savings_goals%rowtype; exists_goal boolean; d date; saved uuid;
begin
 r:=public.phase15_role(p_group);
 if p_operation is null or p_goal is null or p_action is null or p_action not in ('save','archive','move') then raise exception using errcode='22023',message='Operação inválida';end if;
 if p_action='save' and (p_title is null or char_length(btrim(p_title)) not between 1 and 100 or p_target is null or not(p_target>0 and p_target<=1000000000) or round(p_target,2)<>p_target or (p_date is not null and p_date not between date '2020-01-01' and date '2100-12-31') or (p_revision is not null and p_revision<0) or p_archived is not null or p_kind is not null or p_wallet is not null or p_amount is not null) then raise exception using errcode='22023',message='Meta inválida';end if;
 if p_action='archive' and (p_revision is null or p_revision<0 or p_archived is null or p_title is not null or p_target is not null or p_date is not null or p_kind is not null or p_wallet is not null or p_amount is not null) then raise exception using errcode='22023',message='Arquivamento inválido';end if;
 if p_action='move' and (p_kind is null or p_kind not in ('deposit','withdrawal') or p_wallet is null or p_wallet not in ('Conta Principal','Reserva') or p_amount is null or not(p_amount>0 and p_amount<=1000000000) or round(p_amount,2)<>p_amount or p_revision is not null or p_title is not null or p_target is not null or p_date is not null or p_archived is not null) then raise exception using errcode='22023',message='Movimentação inválida';end if;
 h:=sha256(convert_to(jsonb_build_array(p_action,p_goal,p_revision,btrim(p_title),round(p_target,2),p_date,p_archived,p_kind,p_wallet,round(p_amount,2))::text,'UTF8'));
 perform pg_advisory_xact_lock(hashtextextended(p_group::text,15));
 select * into rec from public.android_goal_operations where financial_group_id=p_group and actor_id=u and operation_id=p_operation;
 if found then
  if rec.payload_hash is distinct from h then raise exception using errcode='22023',message='Identificador reutilizado';end if;
  return jsonb_build_object('operation_id',p_operation,'goal_id',rec.goal_id,'result','applied');end if;
 if p_action in ('save','archive') and r is distinct from 'admin' then return jsonb_build_object('operation_id',p_operation,'goal_id',p_goal,'result','denied','reason','permission');end if;
 select * into g from public.savings_goals where financial_group_id=p_group and id=p_goal for update;
 exists_goal:=found;
 if p_action='save' then
  if (exists_goal and (g.archived or p_revision is null or g.revision is distinct from p_revision)) or (not exists_goal and p_revision is not null) then return jsonb_build_object('operation_id',p_operation,'goal_id',p_goal,'result','conflict','reason','changed');end if;
  saved:=public.phase17_save_goal(p_group,p_goal,p_revision,p_title,p_target,p_date);
  if saved is distinct from p_goal then raise exception 'Meta não confirmada';end if;
 elsif p_action='archive' then
  if not exists_goal or g.revision is distinct from p_revision or (p_archived and g.balance<>0) then return jsonb_build_object('operation_id',p_operation,'goal_id',p_goal,'result','conflict','reason','changed');end if;
  perform public.phase17_archive(p_group,p_goal,p_revision,p_archived);
 else
  if not exists_goal or g.archived then return jsonb_build_object('operation_id',p_operation,'goal_id',p_goal,'result','conflict','reason','changed');end if;
  d:=(now() at time zone 'America/Sao_Paulo')::date;
  if (p_kind='deposit' and public.phase17_wallet_balance(p_group,p_wallet,d)<p_amount) or (p_kind='withdrawal' and g.balance<p_amount) then return jsonb_build_object('operation_id',p_operation,'goal_id',p_goal,'result','denied','reason','insufficient');end if;
  saved:=public.phase17_move(p_group,p_operation,p_goal,p_kind,p_wallet,p_amount);
  if saved is distinct from p_operation then raise exception 'Movimentação não confirmada';end if;
 end if;
 insert into public.android_goal_operations(financial_group_id,actor_id,operation_id,payload_hash,goal_id,action) values(p_group,u,p_operation,h,p_goal,p_action);
 return jsonb_build_object('operation_id',p_operation,'goal_id',p_goal,'result','applied');
end $$;
revoke all on function public.android_goal_snapshot(uuid),public.android_goal_operation(uuid,uuid,text,uuid,bigint,text,numeric,date,boolean,text,text,numeric) from public,anon,authenticated;
grant execute on function public.android_goal_snapshot(uuid),public.android_goal_operation(uuid,uuid,text,uuid,bigint,text,numeric,date,boolean,text,text,numeric) to authenticated;
notify pgrst,'reload schema';
commit;
select proname,prosecdef as security_definer,has_function_privilege('authenticated',oid,'EXECUTE') as authenticated_execute,not has_function_privilege('anon',oid,'EXECUTE') as anonymous_blocked from pg_proc where oid in (to_regprocedure('public.android_goal_snapshot(uuid)'),to_regprocedure('public.android_goal_operation(uuid,uuid,text,uuid,bigint,text,numeric,date,boolean,text,text,numeric)')) order by proname;
