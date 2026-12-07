-- Android 1.7.1: execute após 037. Não modifica as tabelas nem as políticas existentes.
begin;
create or replace function public.android_budget_operation(p_group uuid,p_action text,p_id text,p_category text,p_limit numeric,p_expected numeric)
returns jsonb language plpgsql security definer set search_path='' as $$
declare affected integer;
begin
 if public.phase15_role(p_group) is distinct from 'admin' then
  raise exception using errcode='42501',message='Somente administradores podem gerenciar orçamentos';
 end if;
 if p_action is null or p_action not in ('create','edit','delete') then raise exception using errcode='22023',message='Ação inválida';end if;
 if p_action in ('create','edit') and (p_limit is null or p_limit<=0 or p_limit>1000000000 or scale(p_limit)>2) then
  raise exception using errcode='22023',message='Limite inválido';
 end if;
 if p_action='create' then
  if p_category is null or char_length(btrim(p_category)) not between 1 and 100 then raise exception using errcode='22023',message='Categoria inválida';end if;
  insert into public.category_budgets(financial_group_id,category_name,monthly_limit)
   values(p_group,btrim(p_category),p_limit) on conflict(financial_group_id,category_name) do nothing;
 elsif p_action='edit' then
  if p_id is null or p_expected is null then raise exception using errcode='22023',message='Dados incompletos';end if;
  update public.category_budgets set monthly_limit=p_limit where financial_group_id=p_group and id::text=p_id and monthly_limit=p_expected;
 else
  if p_id is null or p_expected is null then raise exception using errcode='22023',message='Dados incompletos';end if;
  delete from public.category_budgets where financial_group_id=p_group and id::text=p_id and monthly_limit=p_expected;
 end if;
 get diagnostics affected=row_count;
 return jsonb_build_object('ok',affected=1,'group',p_group,'conflict',affected=0);
end $$;
revoke all on function public.android_budget_operation(uuid,text,text,text,numeric,numeric) from public,anon,authenticated;
grant execute on function public.android_budget_operation(uuid,text,text,text,numeric,numeric) to authenticated;
notify pgrst,'reload schema';
commit;
