package br.com.financeiropro.app;

import android.app.job.JobParameters;
import android.app.job.JobService;
import android.net.*;
import java.util.concurrent.*;

public final class NativeNotificationJob extends JobService {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private volatile Future<?> task;
    @Override public boolean onStartJob(JobParameters params){
        task=worker.submit(()->{
            try{
                synchronized(NativeStore.LOCK){
                    try{NativeNotifications.due(this,new NativeStore(this).read());}
                    catch(Exception e){NativeNotifications.cancelDue(this);}
                }
                ConnectivityManager cm=getSystemService(ConnectivityManager.class);
                NetworkCapabilities nc=cm.getNetworkCapabilities(cm.getActiveNetwork());
                if(nc!=null&&nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)&&!Thread.currentThread().isInterrupted()){
                    try{NativeUpdater.checkInBackground(this);}catch(Exception ignored){}
                }
            }finally{if(!Thread.currentThread().isInterrupted())jobFinished(params,false);}
        });
        return true;
    }
    @Override public boolean onStopJob(JobParameters params){if(task!=null)task.cancel(true);return true;}
    @Override public void onDestroy(){worker.shutdownNow();super.onDestroy();}
}
