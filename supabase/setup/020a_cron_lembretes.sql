-- Execute após 020_notificacoes.sql. Habilite Cron em Integrations se necessário.
create extension if not exists pg_cron with schema pg_catalog;
select cron.schedule('erp-phase20-reminders','*/5 * * * *',$$select public.phase20_reminders();$$);
select jobname,schedule,active from cron.job where jobname='erp-phase20-reminders';
