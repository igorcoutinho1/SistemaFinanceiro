package br.com.financeiropro.app;

import android.Manifest;
import android.app.*;
import android.app.job.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.Build;
import java.time.*;
import org.json.*;

final class NativeNotifications {
    static final int JOB=1700, DUE=1701, UPDATE=1702, UPDATE_JOB=1703, UPDATE_ONCE=1704;
    private static final String DUE_CHANNEL="finance_due", UPDATE_CHANNEL="app_updates";
    static void schedule(Context c) {
        NotificationManager nm=c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(DUE_CHANNEL,"Vencimentos financeiros",NotificationManager.IMPORTANCE_DEFAULT));
        nm.createNotificationChannel(new NotificationChannel(UPDATE_CHANNEL,"Atualizações do aplicativo",NotificationManager.IMPORTANCE_DEFAULT));
        JobScheduler js=c.getSystemService(JobScheduler.class);
        if(js.getPendingJob(JOB)==null)js.schedule(new JobInfo.Builder(JOB,new ComponentName(c,NativeNotificationJob.class)).setPeriodic(30*60*1000L).setPersisted(true).build());
        scheduleUpdates(c);
    }
    static boolean wantsUpdates(Context c){return c.getSharedPreferences("native_alert_settings",0).getBoolean("updates_enabled",true);}
    private static JobInfo.Builder updateJob(Context c,int id){
        return new JobInfo.Builder(id,new ComponentName(c,NativeUpdateJob.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true);
    }
    static void scheduleUpdates(Context c){
        JobScheduler js=c.getSystemService(JobScheduler.class);
        if(!wantsUpdates(c)&&!NativeUpdater.autoWifi(c)){js.cancel(UPDATE_JOB);js.cancel(UPDATE_ONCE);return;}
        if(js.getPendingJob(UPDATE_JOB)==null){int result=js.schedule(updateJob(c,UPDATE_JOB).setPeriodic(NativeUpdatePolicy.NORMAL).build());c.getSharedPreferences("native_updates",0).edit().putString("schedule_result",result==JobScheduler.RESULT_SUCCESS?"Aceito pelo Android":"Recusado pelo Android").apply();}
    }
    static void refreshUpdates(Context c){
        NativeUpdater.requestRecheck(c);
        scheduleUpdates(c);
        if(wantsUpdates(c)||NativeUpdater.autoWifi(c)){
            JobScheduler js=c.getSystemService(JobScheduler.class);
            if(js.getPendingJob(UPDATE_ONCE)==null)js.schedule(updateJob(c,UPDATE_ONCE).setMinimumLatency(1000L).build());
        }
    }
    static void setUpdateAlerts(Context c,boolean on){
        c.getSharedPreferences("native_alert_settings",0).edit().putBoolean("updates_enabled",on).apply();
        if(!on){cancelUpdate(c);c.getSharedPreferences("native_alerts",0).edit().remove("update_code").remove("update_ready").apply();scheduleUpdates(c);}
        else refreshUpdates(c);
    }
    static String updateDiagnostics(Context c){
        NotificationManager nm=c.getSystemService(NotificationManager.class);
        NotificationChannel channel=nm.getNotificationChannel(UPDATE_CHANNEL);
        JobScheduler js=c.getSystemService(JobScheduler.class);
        boolean scheduled=js.getPendingJob(UPDATE_JOB)!=null;
        int code=c.getSharedPreferences("native_alerts",0).getInt("update_code",0);
        return "Avisos de versão: "+(wantsUpdates(c)?"Ativados":"Desativados")
            +"\nPermissão Android: "+(enabled(c)?"Permitida":"Bloqueada")
            +"\nCanal de atualizações: "+(channel!=null&&channel.getImportance()!=NotificationManager.IMPORTANCE_NONE?"Ativo":"Bloqueado ou indisponível")
            +"\nTarefa periódica com rede: "+(scheduled?"Agendada":"Não agendada")
            +"\nAgendamento: "+c.getSharedPreferences("native_updates",0).getString("schedule_result","Sem registro")
            +"\nÚltima execução do serviço: "+c.getSharedPreferences("native_updates",0).getString("job_status","Ainda não registrada")
            +"\nÚltimo código de versão notificado: "+(code>0?String.valueOf(code):"Nenhum");
    }
    static boolean enabled(Context c) {
        return (Build.VERSION.SDK_INT<33||c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED)
            &&c.getSystemService(NotificationManager.class).areNotificationsEnabled();
    }
    static void settings(Activity a) {
        if(Build.VERSION.SDK_INT>=33&&a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){
            a.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},1700);
        }else{
            a.startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,a.getPackageName()));
        }
    }
    static void test(Activity a){
        schedule(a);
        if(notify(a,UPDATE_CHANNEL,1801,"Financeiro PRO • Teste","Notificações nativas estão habilitadas."))android.widget.Toast.makeText(a,"Notificação de teste enviada.",android.widget.Toast.LENGTH_SHORT).show();
        else android.widget.Toast.makeText(a,"Autorize as notificações e confira o canal de atualizações.",android.widget.Toast.LENGTH_LONG).show();
    }
    static void cancelDue(Context c) {
        c.getSystemService(NotificationManager.class).cancel(DUE);
    }
    static void resetDue(Context c){
        cancelDue(c);c.getSharedPreferences("native_alerts",0).edit().remove("due_day").apply();
    }
    static void cancelUpdate(Context c) {c.getSystemService(NotificationManager.class).cancel(UPDATE);}
    private static boolean notify(Context c,String channel,int id,String title,String message){
        if(!enabled(c))return false;
        NotificationManager nm=c.getSystemService(NotificationManager.class);
        NotificationChannel ch=nm.getNotificationChannel(channel);
        if(ch==null||ch.getImportance()==NotificationManager.IMPORTANCE_NONE)return false;
        Intent intent=new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent tap=PendingIntent.getActivity(c,id,intent,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Notification n=new Notification.Builder(c,channel).setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title).setContentText(message).setStyle(new Notification.BigTextStyle().bigText(message))
            .setVisibility(Notification.VISIBILITY_PRIVATE).setContentIntent(tap).setAutoCancel(true).setOnlyAlertOnce(true).build();
        if(Build.VERSION.SDK_INT>=33&&c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return false;
        try{nm.notify(id,n);return true;}catch(SecurityException denied){return false;}
    }
    static void due(Context c,JSONObject state){
        // Called under the shared store lock. No names, values or account identifiers in notifications.
        if(NativeBackgroundSync.requiresLogin(c)||!c.getSystemService(KeyguardManager.class).isDeviceSecure()||!NativeApi.offlineAllowed(state,System.currentTimeMillis())){cancelDue(c);return;}
        ZonedDateTime now=ZonedDateTime.now(ZoneId.of("America/Sao_Paulo"));LocalDate today=now.toLocalDate();
        if(!today.withDayOfMonth(1).toString().equals(state.optString("month"))){cancelDue(c);return;}
        android.content.SharedPreferences settings=c.getSharedPreferences("native_alert_settings",0);
        if(!settings.getBoolean("due_enabled",true)){cancelDue(c);return;}
        int days=settings.getInt("due_days",3);
        boolean overdue=settings.getBoolean("overdue",true),upcoming=settings.getBoolean("due_upcoming",true),sameDay=settings.getBoolean("due_today",true);
        JSONObject response=state.optJSONObject("reminder_preferences"),shared=response==null?null:response.optJSONObject("preferences");
        if(shared!=null&&now.getHour()<shared.optInt("reminder_hour",8)){c.getSystemService(NotificationManager.class).cancel(DUE);return;}
        boolean invoiceEnabled=shared==null?settings.getBoolean("invoices",true):shared.optBoolean("invoices");
        boolean pending=false,invoice=false,income=false;JSONArray rows=state.optJSONArray("rows");
        if(rows!=null)for(int i=0;i<rows.length();i++){
            JSONObject r=rows.optJSONObject(i);if(r==null||!"pending".equals(r.optString("status")))continue;
            try{
                LocalDate date=LocalDate.parse(r.getString("due_date"));
                if("income".equals(r.optString("type"))&&settings.getBoolean("income",false)&&date.equals(today))income=true;
                if("expense".equals(r.optString("type"))&&matches(date,today,days,upcoming,sameDay,overdue,shared)){
                    if(!r.isNull("card_id")&&!r.isNull("card_reference_date")){if(invoiceEnabled)invoice=true;}
                    else pending=true;
                }
            }catch(Exception ignored){}
        }
        JSONObject boundary=state.optJSONObject("reminder_boundary");
        JSONArray extra=boundary!=null&&today.toString().equals(boundary.optString("day"))?boundary.optJSONArray("rows"):null;
        if(extra!=null)for(int i=0;i<extra.length();i++){
            JSONObject r=extra.optJSONObject(i);if(r==null||!"pending".equals(r.optString("status")))continue;
            try{if(matches(LocalDate.parse(r.getString("due_date")),today,days,upcoming,sameDay,overdue,shared)){
                if(!r.isNull("card_id")&&!r.isNull("card_reference_date")){if(invoiceEnabled)invoice=true;}else pending=true;
            }}catch(Exception ignored){}
        }
        JSONObject invoiceData=state.optJSONObject("invoices");
        JSONArray invoiceRows=invoiceData==null||invoiceData.optBoolean("overflow")?null:invoiceData.optJSONArray("rows");
        if(invoiceEnabled&&invoiceRows!=null)for(int i=0;i<invoiceRows.length();i++){
            JSONObject r=invoiceRows.optJSONObject(i);if(r==null||!"pending".equals(r.optString("status")))continue;
            try{if(matches(LocalDate.parse(r.getString("due_date")),today,days,upcoming,sameDay,overdue,shared)){invoice=true;break;}}catch(Exception ignored){}
        }
        String types=(pending?"Despesas; ":"")+(invoice?"Faturas; ":"")+(income?"Receitas previstas; ":"");
        pending=pending||invoice||income;
        if(!pending){cancelDue(c);return;}
        android.content.SharedPreferences prefs=c.getSharedPreferences("native_alerts",0);
        if(today.toString().equals(prefs.getString("due_day","")))return;
        if(notify(c,DUE_CHANNEL,DUE,"Financeiro PRO • Vencimentos","Lembretes: "+types+"abra o aplicativo para conferir os dados sincronizados."))
            prefs.edit().putString("due_day",today.toString()).apply();
    }
    private static boolean matches(LocalDate date,LocalDate today,int days,boolean upcoming,boolean sameDay,boolean overdue,JSONObject shared){
        return shared==null?NativeReminderPolicy.matches(date,today,days,upcoming,sameDay,overdue):
            NativeReminderPolicy.shared(date,today,shared.optBoolean("due5"),shared.optBoolean("due3"),shared.optBoolean("due0"),shared.optBoolean("overdue"));
    }
    static synchronized void update(Context c,int code,String name,boolean ready){
        android.content.SharedPreferences prefs=c.getSharedPreferences("native_alerts",0);
        if(!wantsUpdates(c))return;
        if(!NativeUpdatePolicy.shouldNotify(BuildConfig.VERSION_CODE,code,prefs.getInt("update_code",0),ready,prefs.getBoolean("update_ready",false)))return;
        if(notify(c,UPDATE_CHANNEL,UPDATE,"Financeiro PRO • "+(ready?"APK pronto":"Nova versão"),"Versão "+name+(ready?" baixada e verificada. Abra o aplicativo para instalar.":" disponível. Abra o aplicativo para atualizar.")))
            prefs.edit().putInt("update_code",code).putBoolean("update_ready",ready).apply();
    }
}
