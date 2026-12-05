package br.com.financeiropro.app;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
public final class NativePackageReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context,Intent intent){
        if(!Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction()))return;
        NativeUpdater.cleanupInstalled(context);
        NativeNotifications.cancelUpdate(context);
        NativeNotifications.schedule(context);
        NativeNotifications.refreshUpdates(context);
        NativeBackgroundSync.schedule(context);
    }
}
