-- Diagnóstico somente leitura: sem dados financeiros ou credenciais.
select c.relname as tabela,c.relrowsecurity as rls,c.relforcerowsecurity as rls_forcado
from pg_class c join pg_namespace n on n.oid=c.relnamespace
where n.nspname='public' and c.relkind in ('r','p') order by c.relname;
select tablename,policyname,cmd,permissive,roles,qual,with_check from pg_policies where schemaname='public' order by tablename,policyname;
select p.proname as funcao,pg_get_function_identity_arguments(p.oid) as argumentos,p.prosecdef as definer,
has_function_privilege('anon',p.oid,'EXECUTE') as anon_executa,
has_function_privilege('authenticated',p.oid,'EXECUTE') as autenticado_executa
from pg_proc p join pg_namespace n on n.oid=p.pronamespace where n.nspname='public' and p.prosecdef order by p.proname;
