package br.com.financeiropro.app;

import android.app.KeyguardManager;
import android.app.job.*;
import android.content.*;
import org.json.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** A single financial worker for every Activity and scheduled job in the app process. */
final class NativeBackgroundSync {
    static final ExecutorService WORKER=Executors.newSingleThreadExecutor();
    static final NativeSyncGate GATE=new NativeSyncGate();
    static final int PERIODIC=1900,PENDING=1901;
    private static android.content.SharedPreferences prefs(Context c){return c.getSharedPreferences("native_sync",0);}
    static boolean enabled(Context c){return prefs(c).getBoolean("enabled",false);}
    static boolean requiresLogin(Context c){return prefs(c).getBoolean("requires_login",false);}
    static void clearLoginFlag(Context c){prefs(c).edit().remove("requires_login").apply();}
    static String status(Context c){return prefs(c).getString("status","Ainda não executada");}
    static void status(Context c,String value){prefs(c).edit().putString("status",value).apply();}
    static void setEnabled(Context c,boolean enabled){
        prefs(c).edit().putBoolean("enabled",enabled).apply();
        JobScheduler js=c.getSystemService(JobScheduler.class);
        if(!enabled){js.cancel(PERIODIC);js.cancel(PENDING);status(c,"Desativada");}
        else schedule(c);
    }
    private static JobInfo.Builder builder(Context c,int id){
        return new JobInfo.Builder(id,new ComponentName(c,NativeFinancialSyncJob.class))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setRequiresBatteryNotLow(true).setRequiresStorageNotLow(true).setPersisted(true);
    }
    static void schedule(Context c){
        if(!enabled(c))return;
        JobScheduler js=c.getSystemService(JobScheduler.class);
        if(js.getPendingJob(PERIODIC)==null){
            int result=js.schedule(builder(c,PERIODIC).setPeriodic(30*60*1000L).build());
            if(result!=JobScheduler.RESULT_SUCCESS)status(c,"Agendamento indisponível");
        }
    }
    static void requestPending(Context c,JSONObject state){
        if(!enabled(c)||state==null||state.optBoolean("blocked"))return;
        if(!hasPending(state))return;
        JobScheduler js=c.getSystemService(JobScheduler.class);
        if(js.getPendingJob(PENDING)==null)js.schedule(builder(c,PENDING).setMinimumLatency(10000L).setBackoffCriteria(30000L,JobInfo.BACKOFF_POLICY_EXPONENTIAL).build());
    }
    static boolean hasPending(JSONObject state){
        JSONArray q=NativeQueue.items(state);
        for(int i=0;i<q.length();i++){JSONObject item=q.optJSONObject(i);if(item!=null&&!NativeMutationPolicy.terminal(item.optString("result")))return true;}return false;
    }
    static boolean eligible(Context c,JSONObject state){
        return enabled(c)&&!requiresLogin(c)&&c.getSystemService(KeyguardManager.class).isDeviceSecure()
            &&state!=null&&!state.optBoolean("blocked")&&NativeIdentity.validId(state.optString("user"))&&NativeIdentity.validId(state.optString("group"))
            &&!state.optString("access").isEmpty()&&!state.optString("refresh").isEmpty();
    }
    static boolean revoked(Exception e){
        return e instanceof NativeApi.MembershipFailure||(e instanceof NativeApi.HttpFailure&&(((NativeApi.HttpFailure)e).status==401||((NativeApi.HttpFailure)e).status==403));
    }
    static JSONObject blocked(JSONObject current) throws Exception {
        JSONObject result=new JSONObject(current.toString()).put("blocked",true).put("validated",0).put("rows",new JSONArray());
        for(String key:new String[]{"access","refresh","account_email","wallets","cards","invoices","goals","calendar","intelligence","reminder_preferences","reminder_boundary","recurring","history","inbox","admin_snapshot","label"})result.remove(key);
        return result;
    }
    static void revoke(Context c,NativeStore store,JSONObject current){
        // Set a durable fail-closed flag before touching the encrypted copy.
        prefs(c).edit().putBoolean("requires_login",true).putBoolean("enabled",false).commit();
        NativeNotifications.cancelDue(c);NativeReceiptCache.cleanup(c,true);NativeReportExport.cleanup(c,true);
        try{
            if(NativeQueue.count(current)>0)store.write(blocked(current));else store.clear();
            clearLoginFlag(c);
        }catch(Exception ignored){/* Retain the queue; the next unlock requires login. */}
        JobScheduler js=c.getSystemService(JobScheduler.class);js.cancel(PERIODIC);js.cancel(PENDING);
        status(c,"Sessão precisa de nova validação");
    }
}
