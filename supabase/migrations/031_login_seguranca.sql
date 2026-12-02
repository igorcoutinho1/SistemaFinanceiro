-- RC2: instalar após 030, antes de usar a nova versão. Backup recomendado.
begin;
-- Este app possui um único vínculo por usuário. Falha sem alterar dados se houver duplicatas.
create unique index if not exists phase31_one_membership on public.memberships(user_id);
create or replace function public.phase31_role(p_group uuid)
returns text language sql stable security definer set search_path='' as $$
 select m.role::text from public.memberships m where auth.uid() is not null and m.user_id=auth.uid() and m.financial_group_id=p_group and m.role in ('admin','member') limit 1
$$;
revoke all on function public.phase31_role(uuid) from public,anon,authenticated;
grant execute on function public.phase31_role(uuid) to anon,authenticated;
create or replace function public.phase31_bootstrap(p_label text)
returns jsonb language plpgsql security definer set search_path='' as $$
declare u uuid:=auth.uid(); g uuid; r text; label text;
begin
 if u is null then raise exception 'Sessão inválida';end if;
 perform pg_advisory_xact_lock(hashtextextended(u::text,31));
 select m.financial_group_id,m.role::text,m.member_label into g,r,label from public.memberships m where m.user_id=u;
 if not found then
  g:=gen_random_uuid();r:='admin';label:=left(coalesce(nullif(btrim(p_label),''),'Titular'),120);
  insert into public.memberships(user_id,financial_group_id,role,member_label) values(u,g,'admin',label);
 end if;
 if g is null or r not in ('admin','member') then raise exception 'Vínculo inválido';end if;
 return jsonb_build_object('financial_group_id',g,'role',r,'member_label',label);
end $$;
revoke all on function public.phase31_bootstrap(text) from public,anon,authenticated;
grant execute on function public.phase31_bootstrap(text) to authenticated;
-- Não instalar se a função legada de convite não for SECURITY DEFINER.
do $$begin
 if not exists(select 1 from pg_proc p where p.oid=to_regprocedure('public.redeem_family_invite(text,text)') and p.prosecdef) then raise exception 'Revisar função de convite antes de instalar RC2';end if;
end $$;
revoke execute on function public.redeem_family_invite(text,text) from public,anon;
grant execute on function public.redeem_family_invite(text,text) to authenticated;
alter table public.memberships enable row level security;
revoke insert,update,delete,truncate on public.memberships from public,anon,authenticated;
revoke select on public.memberships from public,anon;
grant select on public.memberships to authenticated;
drop policy if exists phase31_membership_read_guard on public.memberships;
create policy phase31_membership_read_guard on public.memberships as restrictive for select to public using(auth.uid() is not null and (user_id=auth.uid() or public.phase31_role(financial_group_id)='admin'));
drop policy if exists phase31_membership_read on public.memberships;
create policy phase31_membership_read on public.memberships for select to authenticated using(user_id=auth.uid() or public.phase31_role(financial_group_id)='admin');
drop policy if exists phase31_membership_insert_guard on public.memberships;
create policy phase31_membership_insert_guard on public.memberships as restrictive for insert to public with check(false);
drop policy if exists phase31_membership_update_guard on public.memberships;
create policy phase31_membership_update_guard on public.memberships as restrictive for update to public using(false) with check(false);
drop policy if exists phase31_membership_delete_guard on public.memberships;
create policy phase31_membership_delete_guard on public.memberships as restrictive for delete to public using(false);
-- Guardas restritivas somam-se às permissões existentes; não ampliam escrita.
do $$declare t text;
begin
 foreach t in array array['transactions','category_budgets','card_settings','credit_cards','wallet_movements','savings_goals','savings_movements','recurring_expenses'] loop
  execute format('alter table public.%I enable row level security',t);
  execute format('revoke all on public.%I from public,anon',t);
  execute format('drop policy if exists phase31_family_guard on public.%I',t);
  execute format('create policy phase31_family_guard on public.%I as restrictive for all to public using(public.phase31_role(financial_group_id) is not null) with check(public.phase31_role(financial_group_id) is not null)',t);
 end loop;
end $$;
alter table public.audit_log enable row level security;
revoke all on public.audit_log from public,anon;
drop policy if exists phase31_audit_guard on public.audit_log;
create policy phase31_audit_guard on public.audit_log as restrictive for all to public using(public.phase31_role(financial_group_id)='admin') with check(false);
alter table public.family_notifications enable row level security;
revoke all on public.family_notifications from public,anon;
drop policy if exists phase31_notification_guard on public.family_notifications;
create policy phase31_notification_guard on public.family_notifications as restrictive for all to public using(recipient_id=auth.uid() and public.phase31_role(financial_group_id) is not null) with check(false);
alter table public.family_invites enable row level security;
revoke all on public.family_invites from public,anon;
revoke update,delete,truncate on public.family_invites from authenticated;
grant insert on public.family_invites to authenticated;
drop policy if exists phase31_invite_guard on public.family_invites;
create policy phase31_invite_guard on public.family_invites as restrictive for all to public using(public.phase31_role(financial_group_id)='admin') with check(public.phase31_role(financial_group_id)='admin' and created_by=auth.uid());
drop policy if exists phase31_invite_insert on public.family_invites;
create policy phase31_invite_insert on public.family_invites for insert to authenticated with check(public.phase31_role(financial_group_id)='admin' and created_by=auth.uid());
-- Metas de categoria só podem ser modificadas pelo administrador.
drop policy if exists phase31_budget_insert on public.category_budgets;
create policy phase31_budget_insert on public.category_budgets as restrictive for insert to public with check(public.phase31_role(financial_group_id)='admin');
drop policy if exists phase31_budget_update on public.category_budgets;
create policy phase31_budget_update on public.category_budgets as restrictive for update to public using(public.phase31_role(financial_group_id)='admin') with check(public.phase31_role(financial_group_id)='admin');
drop policy if exists phase31_budget_delete on public.category_budgets;
create policy phase31_budget_delete on public.category_budgets as restrictive for delete to public using(public.phase31_role(financial_group_id)='admin');
notify pgrst,'reload schema';
commit;
select tablename,count(*) as protecoes from pg_policies where schemaname='public' and policyname like 'phase31_%' group by tablename order by tablename;
