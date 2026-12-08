package br.com.financeiropro.app;
import android.app.job.*;
import android.net.*;
import android.os.Handler;
import android.os.Looper;
import java.util.concurrent.*;

public final class NativeUpdateJob extends JobService {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private static final class Run {final JobParameters params;Future<?> task;Run(JobParameters p){params=p;}}
    private final java.util.Map<Integer,Run> runs=new java.util.HashMap<>();
    @Override public boolean onStartJob(JobParameters params){
        Run run=new Run(params),old=runs.put(params.getJobId(),run);
        if(old!=null&&old.task!=null)old.task.cancel(true);
        run.task=worker.submit(()->{
            getSharedPreferences("native_updates",0).edit().putString("job_status",new java.util.Date()+" • iniciada").apply();
            boolean retry=false;
            try{
                ConnectivityManager cm=getSystemService(ConnectivityManager.class);
                NetworkCapabilities nc=cm.getNetworkCapabilities(cm.getActiveNetwork());
                if(nc==null||!nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)){retry=true;getSharedPreferences("native_updates",0).edit().putString("job_status",new java.util.Date()+" • rede não validada").apply();}
                else{boolean checked=NativeUpdater.checkInBackground(this);getSharedPreferences("native_updates",0).edit().putString("job_status",new java.util.Date()+(checked?" • consulta concluída":" • intervalo ainda não vencido ou avisos desativados")).apply();}
            }catch(Exception e){retry=true;getSharedPreferences("native_updates",0).edit().putString("job_status",new java.util.Date()+" • falha ou interrupção").apply();}
            finally{final boolean again=retry;main.post(()->{
                if(runs.get(params.getJobId())==run){runs.remove(params.getJobId());jobFinished(params,again&&(NativeNotifications.wantsUpdates(this)||NativeUpdater.autoWifi(this)));}
            });}
        });return true;
    }
    @Override public boolean onStopJob(JobParameters params){
        Run run=runs.remove(params.getJobId());if(run!=null&&run.task!=null)run.task.cancel(true);
        return NativeNotifications.wantsUpdates(this)||NativeUpdater.autoWifi(this);
    }
    @Override public void onDestroy(){runs.clear();worker.shutdownNow();super.onDestroy();}
}
