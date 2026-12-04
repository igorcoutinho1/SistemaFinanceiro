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
    static final int JOB=1700, DUE=1701, UPDATE=1702;
    private static final String DUE_CHANNEL="finance_due", UPDATE_CHANNEL="app_updates";
    static void schedule(Context c) {
        NotificationManager nm=c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(DUE_CHANNEL,"Vencimentos financeiros",NotificationManager.IMPORTANCE_DEFAULT));
        nm.createNotificationChannel(new NotificationChannel(UPDATE_CHANNEL,"Atualizações do aplicativo",NotificationManager.IMPORTANCE_DEFAULT));
        JobScheduler js=c.getSystemService(JobScheduler.class);
        if(js.getPendingJob(JOB)==null)js.schedule(new JobInfo.Builder(JOB,new ComponentName(c,NativeNotificationJob.class)).setPeriodic(30*60*1000L).setPersisted(true).build());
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
    static void cancelDue(Context c) {
        c.getSystemService(NotificationManager.class).cancel(DUE);
        c.getSharedPreferences("native_alerts",0).edit().remove("due_day").apply();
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
        if(!c.getSystemService(KeyguardManager.class).isDeviceSecure()||!NativeApi.offlineAllowed(state,System.currentTimeMillis())){cancelDue(c);return;}
        LocalDate today=LocalDate.now(ZoneId.of("America/Sao_Paulo"));
        if(!today.withDayOfMonth(1).toString().equals(state.optString("month"))){cancelDue(c);return;}
        android.content.SharedPreferences settings=c.getSharedPreferences("native_alert_settings",0);
        if(!settings.getBoolean("due_enabled",true)){cancelDue(c);return;}
        int days=settings.getInt("due_days",3);
        boolean overdue=settings.getBoolean("overdue",true);
        boolean pending=false;JSONArray rows=state.optJSONArray("rows");
        if(rows!=null)for(int i=0;i<rows.length();i++){
            JSONObject r=rows.optJSONObject(i);if(r==null||!"expense".equals(r.optString("type"))||!"pending".equals(r.optString("status")))continue;
            try{LocalDate date=LocalDate.parse(r.getString("due_date"));if(date.isBefore(today)?overdue:!date.isAfter(today.plusDays(days))){pending=true;break;}}catch(Exception ignored){}
        }
        if(!pending){cancelDue(c);return;}
        android.content.SharedPreferences prefs=c.getSharedPreferences("native_alerts",0);
        if(today.toString().equals(prefs.getString("due_day","")))return;
        if(notify(c,DUE_CHANNEL,DUE,"Financeiro PRO • Vencimentos","Existem despesas pendentes próximas do vencimento ou em atraso. Abra o aplicativo para conferir os dados sincronizados."))
            prefs.edit().putString("due_day",today.toString()).apply();
    }
    static void update(Context c,int code,String name,boolean ready){
        android.content.SharedPreferences prefs=c.getSharedPreferences("native_alerts",0);
        if(code<=BuildConfig.VERSION_CODE||prefs.getInt("update_code",0)>code||(prefs.getInt("update_code",0)==code&&(!ready||prefs.getBoolean("update_ready",false))))return;
        if(notify(c,UPDATE_CHANNEL,UPDATE,"Financeiro PRO • "+(ready?"APK pronto":"Nova versão"),"Versão "+name+(ready?" baixada e verificada. Abra o aplicativo para instalar.":" disponível. Abra o aplicativo para atualizar.")))
            prefs.edit().putInt("update_code",code).putBoolean("update_ready",ready).apply();
    }
}
