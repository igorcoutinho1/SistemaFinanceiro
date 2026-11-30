-- Execute após configurar Vault e implantar notification-worker.
create extension if not exists pg_net with schema extensions;
do $$begin
 if not exists(select 1 from vault.decrypted_secrets where name='phase20_worker_secret' and length(decrypted_secret)>=32) then raise exception 'Configure o segredo no Vault primeiro';end if;
end $$;
select cron.schedule('erp-phase20-delivery','*/2 * * * *',$job$
 select net.http_post(
 url:='https://bwohtlstxxbbinfqbjjm.supabase.co/functions/v1/notification-worker',
 headers:=jsonb_build_object('Content-Type','application/json','X-Worker-Secret',(select decrypted_secret from vault.decrypted_secrets where name='phase20_worker_secret' limit 1)),
 body:='{}'::jsonb,timeout_milliseconds:=30000);
$job$);
select jobname,schedule,active from cron.job where jobname like 'erp-phase20-%' order by jobname;
