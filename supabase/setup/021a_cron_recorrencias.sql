-- Execute após 021_recorrencias.sql. Não altera jobs da Fase 20.
select cron.schedule('erp-phase21-recurring','2,17,32,47 * * * *',$$select public.phase21_run();$$);
select jobname,schedule,active from cron.job where jobname='erp-phase21-recurring';
