package br.com.financeiropro.app;

import android.app.job.*;
import android.net.*;
import android.os.Handler;
import android.os.Looper;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONObject;

public final class NativeFinancialSyncJob extends JobService {
    private final Handler main=new Handler(Looper.getMainLooper());
    private static final class Run {
        final JobParameters params;
        final AtomicBoolean stopped=new AtomicBoolean();
        Run(JobParameters p){params=p;}
    }
    private final java.util.Map<Integer,Run> runs=new java.util.HashMap<>();
    @Override public boolean onStartJob(JobParameters params){
        Run run=new Run(params);Run previous=runs.put(params.getJobId(),run);if(previous!=null)previous.stopped.set(true);
        NativeBackgroundSync.WORKER.execute(()->{
            boolean retry=false,entered=false;
            try{
                if(run.stopped.get()||!NativeBackgroundSync.enabled(this))return;
                NativeStore store=new NativeStore(this);
                if(!store.exists())return;
                JSONObject current=store.read();
                if(!NativeBackgroundSync.eligible(this,current))return;
                ConnectivityManager cm=getSystemService(ConnectivityManager.class);
                NetworkCapabilities nc=cm.getNetworkCapabilities(cm.getActiveNetwork());
                if(nc==null||!nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)){retry=true;return;}
                boolean pending=NativeBackgroundSync.hasPending(current);
                if(!pending&&(params.getJobId()==NativeBackgroundSync.PENDING||NativeSyncPolicy.recentlyValidated(System.currentTimeMillis(),current.optLong("validated"))))return;
                if(!NativeBackgroundSync.GATE.beginBackground()){retry=params.getJobId()==NativeBackgroundSync.PENDING;return;}
                entered=true;
                try{
                    JSONObject next=new JSONObject(current.toString());
                    new NativeApi(()->run.stopped.get()||!NativeBackgroundSync.enabled(this)||!getSystemService(android.app.KeyguardManager.class).isDeviceSecure()).synchronize(next,store);
                    NativeBackgroundSync.status(this,"Concluída em "+java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT,java.text.DateFormat.SHORT,new java.util.Locale("pt","BR")).format(new java.util.Date()));
                    retry=params.getJobId()==NativeBackgroundSync.PENDING&&NativeBackgroundSync.hasPending(next);
                }catch(Exception e){
                    if(NativeBackgroundSync.revoked(e))NativeBackgroundSync.revoke(this,store,current);
                    else if(!run.stopped.get()){NativeBackgroundSync.status(this,"Sincronização pendente • nova tentativa automática");retry=true;}
                }
            }catch(Exception e){if(!run.stopped.get()){NativeBackgroundSync.status(this,"Não foi possível acessar a cópia protegida");retry=true;}}
            finally{
                if(entered)NativeBackgroundSync.GATE.endBackground();
                final boolean again=retry;
                main.post(()->{if(runs.get(params.getJobId())==run){runs.remove(params.getJobId());if(!run.stopped.get())jobFinished(params,again&&NativeBackgroundSync.enabled(this));}});
            }
        });
        return true;
    }
    @Override public boolean onStopJob(JobParameters params){Run run=runs.remove(params.getJobId());if(run!=null)run.stopped.set(true);return NativeBackgroundSync.enabled(this);}
    @Override public void onDestroy(){for(Run run:runs.values())run.stopped.set(true);runs.clear();super.onDestroy();}
}
